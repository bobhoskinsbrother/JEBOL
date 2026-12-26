package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;
import org.jebol.devtools.Manual;
import org.jebol.devtools.Manual.Page;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class ToolServer {

    private static final List<String> WITH_HANDSHAKE = List.of("2025-11-25", "2025-06-18", "2024-11-05");
    private static final List<String> EACH_REQUEST_ALONE = List.of("2026-07-28");
    private static final String PROTOCOL = "io.modelcontextprotocol/";
    private static final int MILLISECONDS_BEFORE_LISTING_AGAIN = 5_000;
    private static final int SECONDS_BETWEEN_LOOKS = 1;
    private static final String MANUAL = "jebol://manual/";
    private static final String MARKDOWN = "text/markdown";

    private enum Form {
        WITH_HANDSHAKE,
        EACH_REQUEST_ALONE
    }

    private final Message ourselves;
    private final String instructions;
    private final List<Tool> tools;
    private final Manual manual;
    private final Map<Object, Thread> working = new ConcurrentHashMap<>();
    private Optional<List<Tool>> listed = Optional.empty();
    private volatile boolean handsWereShaken;

    ToolServer(String version, String instructions, List<Tool> tools, Manual manual) {
        this.ourselves = Message.empty().with("name", "jebol").with("title", "JEBOL dev tools")
                .with("version", version);
        this.instructions = instructions;
        this.tools = tools;
        this.manual = manual;
    }

    void serve(InputStream arriving, OutputStream leaving) throws IOException {
        BufferedReader lines = new BufferedReader(new InputStreamReader(arriving, StandardCharsets.UTF_8));
        try (ScheduledExecutorService watch =
                     Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory())) {
            watch.scheduleWithFixedDelay(() -> tellIfListChanged(leaving), SECONDS_BETWEEN_LOOKS,
                    SECONDS_BETWEEN_LOOKS, TimeUnit.SECONDS);
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (!line.isBlank()) {
                    take(line, leaving);
                }
            }
        } finally {
            working.values().forEach(Thread::interrupt);
        }
    }

    private void take(String line, OutputStream leaving) {
        Message request;
        try {
            request = Message.read(line);
        } catch (IllegalArgumentException unreadable) {
            write(leaving, refusal(RequestRefused.unreadable(unreadable.getMessage())));
            return;
        }
        Object id = request.fields().get("id");
        String method = request.text("method").orElse("");
        if (id == null) {
            hear(method, request.part("params"));
            return;
        }
        try {
            Form form = findForm(method, request.part("params"));
            if (method.equals("tools/call")) {
                use(form, id, request.part("params"), leaving);
            } else {
                write(leaving, answerTo(id, complete(form, method, request.part("params"))));
            }
        } catch (RequestRefused refused) {
            write(leaving, refusal(refused).with("id", id));
        }
    }

    private void hear(String notification, Message params) {
        if (notification.equals("notifications/cancelled")) {
            Optional.ofNullable(params.fields().get("requestId")).map(working::remove).ifPresent(Thread::interrupt);
        }
    }

    private Form findForm(String method, Message params) throws RequestRefused {
        if (method.equals("initialize")) {
            handsWereShaken = true;
            return Form.WITH_HANDSHAKE;
        }
        Message meta = params.part("_meta");
        Optional<String> version = meta.text(PROTOCOL + "protocolVersion");
        if (version.isPresent() && !WITH_HANDSHAKE.contains(version.get())) {
            requireVersionWeHave(version.get());
            if (!meta.fields().containsKey(PROTOCOL + "clientCapabilities")) {
                throw RequestRefused.makesNoSense("_meta needs " + PROTOCOL + "clientCapabilities");
            }
            return Form.EACH_REQUEST_ALONE;
        }
        if (!handsWereShaken && !method.equals("ping")) {
            throw RequestRefused.makesNoSense("begin with initialize, or say " + PROTOCOL
                    + "protocolVersion in each request's _meta");
        }
        return Form.WITH_HANDSHAKE;
    }

    private static void requireVersionWeHave(String version) throws RequestRefused {
        if (!EACH_REQUEST_ALONE.contains(version)) {
            throw RequestRefused.unknownVersion(version, EACH_REQUEST_ALONE);
        }
    }

    private Message complete(Form form, String method, Message params) throws RequestRefused {
        return switch (method) {
            case "initialize" -> shakeHands(params);
            case "server/discover" -> finish(form, cacheable(form, describeServer()
                    .with("supportedVersions", EACH_REQUEST_ALONE)));
            case "ping" -> finish(form, Message.empty());
            case "tools/list" -> finish(form, cacheable(form, Message.empty()
                    .with("tools", listAgain().stream().map(Tool::describe).toList())));
            case "resources/list" -> finish(form, cacheable(form, Message.empty()
                    .with("resources", manual.pages().stream().map(ToolServer::describePage).toList())));
            case "resources/templates/list" -> finish(form, cacheable(form, Message.empty()
                    .with("resourceTemplates", List.of())));
            case "resources/read" -> finish(form, cacheable(form, readPage(form, params.text("uri").orElse(""))));
            default -> throw RequestRefused.noSuchMethod(method);
        };
    }

    private static Message describePage(Page page) {
        return Message.empty().with("uri", MANUAL + page.name()).with("name", page.name())
                .with("title", page.title()).with("mimeType", MARKDOWN);
    }

    private Message readPage(Form form, String address) throws RequestRefused {
        Page page = Optional.of(address).filter(asked -> asked.startsWith(MANUAL))
                .flatMap(asked -> manual.find(asked.substring(MANUAL.length())))
                .orElseThrow(() -> RequestRefused.noResource(address, form == Form.WITH_HANDSHAKE));
        return Message.empty().with("contents", List.of(Message.empty()
                .with("uri", address).with("mimeType", MARKDOWN).with("text", page.read())));
    }

    private synchronized List<Tool> listAgain() {
        List<Tool> offered = tools.stream().filter(Tool::isOffered).toList();
        listed = Optional.of(offered);
        return offered;
    }

    private synchronized void tellIfListChanged(OutputStream leaving) {
        if (handsWereShaken && listed.isPresent() && !listed.get().equals(listAgain())) {
            write(leaving, Message.empty().with("jsonrpc", "2.0")
                    .with("method", "notifications/tools/list_changed"));
        }
    }

    private Message shakeHands(Message params) {
        String wanted = params.text("protocolVersion").orElse("");
        return describeServer()
                .with("protocolVersion", WITH_HANDSHAKE.contains(wanted) ? wanted : WITH_HANDSHAKE.getFirst())
                .with("serverInfo", ourselves);
    }

    private Message describeServer() {
        return Message.empty()
                .with("capabilities", Message.empty()
                        .with("tools", Message.empty().with("listChanged", true)).with("resources", Message.empty()))
                .with("instructions", instructions);
    }

    private static Message cacheable(Form form, Message result) {
        return form == Form.WITH_HANDSHAKE ? result
                : result.with("ttlMs", MILLISECONDS_BEFORE_LISTING_AGAIN).with("cacheScope", "public");
    }

    private Message finish(Form form, Message result) {
        return form == Form.WITH_HANDSHAKE ? result
                : result.with("resultType", "complete")
                        .with("_meta", Message.empty().with(PROTOCOL + "serverInfo", ourselves));
    }

    private void use(Form form, Object id, Message params, OutputStream leaving) throws RequestRefused {
        String name = params.text("name").orElse("");
        Tool tool = tools.stream().filter(each -> each.name().equals(name)).findFirst()
                .orElseThrow(() -> RequestRefused.makesNoSense("there is no tool " + name));
        tellIfListChanged(leaving);
        Thread work = Thread.ofVirtual().unstarted(() -> {
            Message result = finish(form, useTool(tool, params.part("arguments")));
            if (working.remove(id) != null) {
                write(leaving, answerTo(id, result));
            }
        });
        working.put(id, work);
        work.start();
    }

    private static Message useTool(Tool tool, Message arguments) {
        try {
            return tool.use(arguments).describe();
        } catch (ToolFailed failed) {
            return say(failed.getMessage()).with("isError", true);
        } catch (RuntimeException unexpected) {
            return say("the dev tools failed: " + unexpected).with("isError", true);
        }
    }

    private static Message say(String text) {
        return ToolAnswer.said(text).describe();
    }

    private static Message answerTo(Object id, Message result) {
        return Message.empty().with("jsonrpc", "2.0").with("id", id).with("result", result);
    }

    private static Message refusal(RequestRefused refused) {
        return Message.empty().with("jsonrpc", "2.0").with("error", refused.error());
    }

    private static void write(OutputStream leaving, Message message) {
        byte[] line = (message.write() + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (leaving) {
            try {
                leaving.write(line);
                leaving.flush();
            } catch (IOException gone) {
                throw new UncheckedIOException(gone);
            }
        }
    }
}
