package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.devtools.Workbench;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;
import dev.jebol.devtools.llm.AppInHand.Wait;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LocalService implements WebSocket.Listener, AutoCloseable {

    record RunningApp(int port, String place, String address, boolean external) {
    }

    private static final class ServiceGone extends ToolFailed {

        private static final long serialVersionUID = 1L;

        private ServiceGone() {
            super(UNREACHABLE);
        }
    }

    private static final String UNREACHABLE = "cannot connect to the dev tools' service";
    private static final Duration LONGEST_HANDSHAKE = Duration.ofSeconds(10);
    private static final int REFUSED_BY_THE_SERVICE = 403;
    private static final Pattern FAILED_STEP = Pattern.compile("^The steps failed at position (\\d+): ");

    private final StringBuilder partial = new StringBuilder();
    private final BlockingQueue<String> answers = new LinkedBlockingQueue<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .proxy(HttpClient.Builder.NO_PROXY).build();
    private final WebSocket socket;
    private final Path app;
    private int number;
    private boolean joined;
    private boolean firstMessage = true;

    private LocalService(URI address, Path app) {
        this.app = app.toAbsolutePath().normalize();
        try {
            socket = http.newWebSocketBuilder().connectTimeout(LONGEST_HANDSHAKE).buildAsync(address, this).join();
        } catch (CompletionException unavailable) {
            http.shutdownNow();
            if (isServiceGone(unavailable.getCause())) {
                throw new ServiceGone();
            }
            throw new ToolFailed(UNREACHABLE);
        }
    }

    private static boolean isServiceGone(Throwable cause) {
        if (cause instanceof WebSocketHandshakeException refused) {
            return refused.getResponse().statusCode() != REFUSED_BY_THE_SERVICE;
        }
        return cause instanceof IOException && !(cause instanceof HttpTimeoutException);
    }

    public static boolean isRunning() {
        return withService("owner", 3, Path.of(""), service -> {
            service.close();
            return Optional.of(service);
        }).isPresent();
    }

    private static <T> Optional<T> withService(String role, int keyAt, Path app,
                                               Function<LocalService, Optional<T>> use) {
        Path file = Workbench.connectionFile();
        if (!hasContent(file)) {
            return Optional.empty();
        }
        LocalService service;
        try {
            service = new LocalService(readAddress(file, role, keyAt), app);
        } catch (ServiceGone gone) {
            return Optional.empty();
        }
        return use.apply(service);
    }

    private static boolean hasContent(Path file) {
        try {
            return Files.size(file) > 0;
        } catch (IOException missing) {
            return false;
        }
    }

    private static URI readAddress(Path file, String role, int keyAt) {
        try {
            List<Value> fields = read(Files.readString(file));
            if (fields.size() == 6 && is(fields.getFirst(), "port") && fields.get(1) instanceof IntegerValue port
                    && port.magnitude() > 0 && port.magnitude() <= 65535
                    && is(fields.get(keyAt - 1), role) && fields.get(keyAt) instanceof StringValue key
                    && key.text().matches("[0-9a-fA-F]{64}")) {
                return URI.create("ws://127.0.0.1:" + port.magnitude() + "/" + key.text());
            }
        } catch (IOException unreadable) {
            throw new ToolFailed("cannot read " + file);
        }
        throw new ToolFailed("invalid dev tools connection file");
    }

    static Optional<LocalService> connect(Path app) {
        if (!Files.isRegularFile(app.resolve("app.reb"))
                || findRun(app).filter(RunningApp::external).isPresent()) {
            return Optional.empty();
        }
        return withService("llm", 5, app, service -> service.openApp(app));
    }

    private Optional<LocalService> openApp(Path folder) {
        try {
            checkVersion();
            ask("open-app " + absoluteFile(folder));
            joined = true;
            return Optional.of(this);
        } catch (RuntimeException failed) {
            close();
            throw failed;
        }
    }

    static Optional<RunningApp> findRun(Path app) {
        return withService("owner", 3, app, LocalService::findRegisteredRun);
    }

    private Optional<RunningApp> findRegisteredRun() {
        try (this) {
            checkVersion();
            List<Value> answer = ask("get-registered-run " + absoluteFile(app), Duration.ZERO);
            if (answer.size() == 2) {
                return Optional.empty();
            }
            if (answer.size() == 6 && answer.get(2) instanceof IntegerValue port
                    && port.magnitude() > 0 && port.magnitude() <= 65535
                    && answer.get(3) instanceof WordValue place && answer.get(4) instanceof StringValue address
                    && answer.get(5) instanceof LogicValue external) {
                String where = place.canonical().equals("window") ? "here" : place.canonical();
                return Optional.of(new RunningApp((int) port.magnitude(), where, address.text(), external.truth()));
            }
            throw new ToolFailed("expected information about the running app");
        }
    }

    private void checkVersion() {
        List<Value> message = readBlock(receive(5));
        if (message.size() != 5 || !is(message.getFirst(), "service-version") || !is(message.get(3), "messages")
                || !(message.getLast() instanceof IntegerValue version)) {
            throw new ToolFailed("expected the dev tools' service version");
        }
        if (version.magnitude() != 1) {
            throw new ToolFailed("unsupported dev tools message version " + version.magnitude() + ", expected 1");
        }
    }

    boolean isFor(Path folder) {
        return app.equals(folder.toAbsolutePath().normalize());
    }

    static String absoluteFile(Path path) {
        return "%" + path.toUri().getRawPath().replaceFirst("^/([A-Za-z]):/", "/$1/");
    }

    static String quote(String text) {
        return Molder.mold(StringValue.of(text));
    }

    private static String target(Optional<String> where) {
        return where.map(place -> " target " + place).orElse("");
    }

    String describeDialect(String name, Optional<String> command) {
        return askText("describe-dialect " + name + command.map(word -> " " + quote(word.strip())).orElse(""));
    }

    String describeWord(String name) {
        return askText("describe-word " + quote(name));
    }

    String checkDialect(String name, String code, Optional<String> where) {
        return askText("check-dialect " + name + " " + quote(code) + target(where));
    }

    ToolAnswer seeApp(Optional<Integer> window, boolean picture) {
        List<Value> answer = ask("list-windows with-text" + window.map(number -> " window " + number).orElse("")
                + (picture ? " with-picture" : ""));
        BinaryValue png = field(answer, "picture", BinaryValue.class).orElse(null);
        return ToolAnswer.shown(windowText(answer),
                png == null ? "" : Base64.getEncoder().encodeToString(png.asOctets()));
    }

    String useApp(Optional<String> steps, Duration longest) {
        String request = steps.map(source -> "perform-steps " + quote(source)).orElse("repeat-steps");
        List<Value> answer;
        try {
            answer = ask(request + " with-text timeout " + longest.toSeconds(), longest);
        } catch (ToolFailed failure) {
            Matcher failed = FAILED_STEP.matcher(failure.getMessage());
            if (steps.isPresent() && failed.find()) {
                int position = Integer.parseInt(failed.group(1));
                throw new ToolFailed(new StepLines(steps.get()).findStep(position)
                        .map(line -> "The steps ended at " + line.describe() + "\n" + failure.getMessage().substring(failed.end()))
                        .orElse(failure.getMessage()));
            }
            throw failure;
        }
        String elapsed = field(answer, "elapsed-ms", IntegerValue.class)
                .map(time -> "Done in " + TestOutcome.describeTime(time.magnitude()) + ".").orElse("Done.");
        String status = new ServiceApp(this).check(new Wait(Optional.empty(), Duration.ZERO));
        return elapsed + "\n\n" + status + "\n\n" + windowText(answer);
    }

    private static String windowText(List<Value> answer) {
        return field(answer, "text", StringValue.class).map(StringValue::text)
                .orElseThrow(() -> new ToolFailed("expected a window description from the service"));
    }

    static <T extends Value> Optional<T> field(List<Value> answer, String name, Class<T> type) {
        for (int at = 2; at + 1 < answer.size(); at += 2) {
            if (is(answer.get(at), name) && type.isInstance(answer.get(at + 1))) {
                return Optional.of(type.cast(answer.get(at + 1)));
            }
        }
        return Optional.empty();
    }

    String askText(String request) {
        List<Value> answer = ask(request);
        if (answer.size() == 4 && is(answer.get(2), "text") && answer.getLast() instanceof StringValue text) {
            return text.text();
        }
        throw new ToolFailed("expected text from the service");
    }

    String evaluate(String code, Optional<String> where, int call, Duration longest) {
        List<Value> answer = ask("evaluate-code " + quote(code) + target(where) + " call " + call
                + " timeout " + longest.toSeconds(), longest);
        if (answer.size() < 6 || !is(answer.get(2), "value") || !(answer.get(3) instanceof StringValue value)
                || !is(answer.get(4), "type") || !(answer.get(5) instanceof WordValue type)) {
            throw new ToolFailed("expected a value and its type from the service");
        }
        String output = is(answer.get(answer.size() - 2), "output") && answer.getLast() instanceof StringValue printed
                ? printed.text() : "";
        return output + EvaluatedCode.describeValue(Message.empty().with("result", value.text()).with("type", type.spelling()));
    }

    String file(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        if (!absolute.startsWith(app)) {
            throw new ToolFailed("Choose a path inside the app.");
        }
        return absolute.equals(app) ? "%./" : "%" + app.toUri().relativize(absolute.toUri()).getRawPath();
    }

    String runScript(Optional<Path> script, Optional<String> code, Optional<Path> folder, List<String> grants,
                     Duration longest) {
        String source = script.map(this::file).or(() -> code.map(LocalService::quote))
                .orElseThrow(() -> new ToolFailed("run_script needs script or code"));
        for (String grant : grants) {
            if (!List.of("read", "write", "clock", "network").contains(grant)) {
                throw new ToolFailed(grant + " cannot be given");
            }
        }
        List<Value> answer = ask("run-script " + source + folder.map(path -> " folder " + file(path)).orElse("")
                + " grant [" + String.join(" ", grants) + "] timeout " + longest.toSeconds(), longest);
        if (answer.size() != 8 || !is(answer.get(2), "outcome") || !(answer.get(3) instanceof StringValue outcome)
                || !is(answer.get(4), "output") || !(answer.get(5) instanceof StringValue printed)
                || !is(answer.get(6), "service-requests") || !(answer.get(7) instanceof AnyBlockValue requests)) {
            throw new ToolFailed("expected a script outcome from the service");
        }
        return UntrustedScript.describeOutcome(outcome.text(), printed.text(), requests.remaining().stream()
                .map(item -> ((StringValue) item).text()).toList(), longest);
    }

    boolean isConnected() {
        return !socket.isInputClosed() && !socket.isOutputClosed();
    }

    private static List<Value> read(String message) {
        return Transcoder.transcode(message).values().map(AnyBlockValue::remaining)
                .orElseThrow(() -> new ToolFailed("cannot read the dev tools' message"));
    }

    static boolean is(Value value, String name) {
        return value instanceof WordValue word && word.canonical().equals(name);
    }

    List<Value> ask(String request) {
        return ask(request, Duration.ofSeconds(70));
    }

    synchronized List<Value> ask(String request, Duration longest) {
        try {
            socket.sendText("[" + ++number + " " + request + "]", true).join();
        } catch (CompletionException closed) {
            throw new ToolFailed("the dev tools' service closed the connection");
        }
        long seconds = request.equals("leave-app") ? 5 : Math.max(0, longest.toSeconds()) + 25;
        return readAnswer(readBlock(receive(seconds)));
    }

    private String receive(long seconds) {
        try {
            String reply = answers.poll(seconds, TimeUnit.SECONDS);
            if (reply == null) {
                socket.abort();
                throw new ToolFailed("the dev tools' service did not answer");
            }
            if (reply.isEmpty()) {
                throw new ToolFailed("the dev tools' service closed the connection");
            }
            return reply;
        } catch (InterruptedException stopped) {
            socket.abort();
            Thread.currentThread().interrupt();
            throw new ToolFailed("interrupted while waiting for the dev tools' service");
        }
    }

    private static List<Value> readBlock(String reply) {
        List<Value> values = read(reply);
        if (values.size() != 1 || !(values.getFirst() instanceof AnyBlockValue block)) {
            throw new ToolFailed("expected one block from the dev tools' service");
        }
        return block.remaining();
    }

    private List<Value> readAnswer(List<Value> answer) {
        if (answer.size() < 2 || !(answer.getFirst() instanceof IntegerValue id) || id.magnitude() != number) {
            throw new ToolFailed("expected an answer to request " + number);
        }
        if (is(answer.get(1), "succeeded")) {
            return answer;
        }
        if (answer.size() == 4 && is(answer.get(1), "failed") && is(answer.get(2), "reason")
                && answer.getLast() instanceof StringValue reason) {
            throw new ToolFailed(reason.text());
        }
        throw new ToolFailed("unexpected answer from the dev tools' service");
    }

    @Override
    public CompletionStage<?> onText(WebSocket source, CharSequence data, boolean last) {
        partial.append(data);
        if (last) {
            if (firstMessage || partial.length() > 1 && Character.isDigit(partial.charAt(1))) {
                answers.add(partial.toString());
            }
            firstMessage = false;
            partial.setLength(0);
        }
        return WebSocket.Listener.super.onText(source, data, last);
    }

    @Override
    public CompletionStage<?> onClose(WebSocket source, int status, String reason) {
        answers.add("");
        return WebSocket.Listener.super.onClose(source, status, reason);
    }

    @Override
    public void onError(WebSocket source, Throwable error) {
        answers.add("");
    }

    @Override
    public synchronized void close() {
        try {
            if (joined && isConnected()) {
                joined = false;
                ask("leave-app");
            }
        } catch (ToolFailed closed) {
            joined = false;
        } finally {
            socket.abort();
            http.shutdownNow();
        }
    }
}
