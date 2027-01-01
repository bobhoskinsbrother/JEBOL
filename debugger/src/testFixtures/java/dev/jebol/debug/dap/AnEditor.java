package dev.jebol.debug.dap;

import dev.jebol.domain.value.Lists;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

public final class AnEditor {

    private static final String CONNECTION_ENDED = "connection ended";
    private static final int LONGEST_WAIT = 60;
    private static final List<String> COME_AT_ANY_TIME = List.of("output", "runWaits");

    private final MessageStream stream;
    private final OutputStream leaving;
    private final BlockingQueue<Message> events = new LinkedBlockingQueue<>();
    private final Map<Integer, CompletableFuture<Message>> awaited = new ConcurrentHashMap<>();
    private final List<String> arrived = new CopyOnWriteArrayList<>();
    private final List<Integer> numbers = new CopyOnWriteArrayList<>();
    private final StringBuffer printed = new StringBuffer();
    private int asked;
    private List<Integer> breakpointIds = List.of();

    public AnEditor(InputStream arriving, OutputStream leaving) {
        this.stream = new MessageStream(arriving, leaving);
        this.leaving = leaving;
        Thread receiving = new Thread(this::receive, "an-editor");
        receiving.setDaemon(true);
        receiving.start();
    }

    private void receive() {
        try {
            for (Optional<Message> next = stream.read(); next.isPresent(); next = stream.read()) {
                receive(next.get());
            }
        } catch (IOException closed) {
            arrived.add(closed.toString());
        }
        events.add(Message.empty().with("event", CONNECTION_ENDED));
        awaited.values().forEach(answer -> answer.completeExceptionally(new IOException(CONNECTION_ENDED)));
    }

    List<Integer> listNumbers() {
        return numbers;
    }

    private void receive(Message message) {
        numbers.add(message.number("seq").orElseThrow());
        if (message.text("type").equals(Optional.of("response"))) {
            arrived.add("answer to " + message.text("command").orElse(""));
            answerTo(message.number("request_seq").orElseThrow()).complete(message);
            return;
        }
        String event = message.text("event").orElseThrow();
        if (event.equals("output")) {
            printed.append(message.part("body").text("output").orElseThrow());
        } else {
            arrived.add(event);
        }
        events.add(message);
    }

    private CompletableFuture<Message> answerTo(int request) {
        return awaited.computeIfAbsent(request, unanswered -> new CompletableFuture<>());
    }

    CompletableFuture<Message> send(String command, Message arguments) {
        asked++;
        stream.send(Message.empty().with("type", "request").with("seq", asked)
                .with("command", command).with("arguments", arguments).write());
        return answerTo(asked);
    }

    Message ask(String command, Message arguments) {
        Message answer = awaitAnswer(command, arguments);
        assertThat(answer.isSet("success")).as(answer.write()).isTrue();
        return answer.part("body");
    }

    public void ask(String command) {
        ask(command, Message.empty());
    }

    String refusalOf(String command, Message arguments) {
        Message answer = awaitAnswer(command, arguments);
        assertThat(answer.isSet("success")).as(answer.write()).isFalse();
        return answer.text("message").orElseThrow();
    }

    Message awaitEvent(String name) {
        while (true) {
            Message event = takeEvent();
            String arrivedNow = event.text("event").orElseThrow();
            if (arrivedNow.equals(name)) {
                return event.part("body");
            }
            assertThat(COME_AT_ANY_TIME).as("while waiting for " + name + ", after " + printed)
                    .contains(arrivedNow);
        }
    }

    private Message takeEvent() {
        try {
            Message next = events.poll(LONGEST_WAIT, TimeUnit.SECONDS);
            assertThat(next).as("the debugger said nothing for " + LONGEST_WAIT + " seconds, after " + arrived
                    + " and printing " + printed).isNotNull();
            return next;
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
    }

    private Message awaitAnswer(String command, Message arguments) {
        try {
            return send(command, arguments).get(LONGEST_WAIT, TimeUnit.SECONDS);
        } catch (TimeoutException unanswered) {
            throw new AssertionError(command + " was not answered in " + LONGEST_WAIT + " seconds, after " + arrived,
                    unanswered);
        } catch (InterruptedException | ExecutionException ended) {
            throw new IllegalStateException(ended);
        }
    }

    public void initialize() {
        ask("initialize", Message.empty().with("clientID", "test").with("clientName", "a test").with("linesStartAt1", true));
    }

    public void launch(String program, String folder, String... arguments) {
        ask("launch", Message.empty().with("program", program).with("cwd", folder)
                .with("args", List.of(arguments)));
        awaitEvent("initialized");
    }

    public void launchStoppingAtEntry(String program, String folder) {
        ask("launch", Message.empty().with("program", program).with("cwd", folder).with("stopOnEntry", true));
        awaitEvent("initialized");
    }

    public String refusalToLaunch(String program, String folder, String... switches) {
        return refusalOf("launch", Message.empty().with("program", program).with("cwd", folder)
                .with("switches", List.of(switches)));
    }

    public String refusalToAttach() {
        return refusalOf("attach", Message.empty());
    }

    public void stopAtErrors(String which) {
        ask("setExceptionBreakpoints", Message.empty().with("filters", List.of(which)));
    }

    public void attach() {
        ask("attach");
        awaitEvent("initialized");
    }

    public String checkFiles() {
        Message copy = ask("checkFiles", Message.empty());
        return "run " + copy.number("run").orElseThrow()
                + (copy.isSet("isOpen") ? "" : ", not open")
                + copy.text("ending").map(how -> ": " + how).orElse("")
                + copy.texts("problems").stream().map(problem -> "\n" + problem).collect(Collectors.joining());
    }

    public void joinRun() {
        if (!ask("checkFiles", Message.empty()).isSet("hasBegun")) {
            awaitRunBegan();
        }
    }

    public int awaitRunBegan() {
        return awaitEvent("runBegan").number("run").orElseThrow();
    }

    public String awaitRunEnded() {
        return awaitEvent("runEnded").text("ending").orElseThrow();
    }

    public void awaitRunWaits() {
        awaitEvent("runWaits");
    }

    public String awaitWork() {
        while (true) {
            Message event = takeEvent();
            if (event.text("event").equals(Optional.of("workNoted"))) {
                return event.part("body").text("by").orElseThrow() + ": " + event.part("body").text("text").orElseThrow();
            }
        }
    }

    public String awaitMoved() {
        Message event = awaitEvent("breakpoint");
        assertThat(event.text("reason")).contains("changed");
        Message moved = event.part("breakpoint");
        String which = List.of("first", "second", "third")
                .get(breakpointIds.indexOf(moved.number("id").orElseThrow()));
        return which + " to " + (moved.isSet("verified") ? moved.number("line").orElseThrow() : "nowhere");
    }

    public String setBreakpoints(String path, Integer... lines) {
        List<Message> standing = ask("setBreakpoints", Message.empty()
                .with("source", Message.empty().with("path", path))
                .with("breakpoints", List.of(lines).stream().map(line -> Message.empty().with("line", line)).collect(Lists.snapshot())))
                .parts("breakpoints");
        breakpointIds = standing.stream().map(each -> each.number("id").orElseThrow()).collect(Lists.snapshot());
        return standing.stream()
                .map(each -> each.isSet("verified")
                        ? String.valueOf(each.number("line").orElseThrow())
                        : each.text("message").orElseThrow())
                .collect(Collectors.joining(", "));
    }

    public String awaitStop() {
        return awaitStopReason() + " " + describeCalls();
    }

    public String awaitStopReason() {
        return awaitEvent("stopped").text("reason").orElseThrow();
    }

    public String describeCalls() {
        return ask("stackTrace", Message.empty().with("threadId", 1)).parts("stackFrames").stream()
                .map(frame -> frame.text("name").orElseThrow() + ":" + frame.number("line").orElseThrow())
                .collect(Collectors.joining(" "));
    }

    public String findPathOfNewestCall() {
        return ask("stackTrace", Message.empty()).parts("stackFrames").get(0).part("source").text("path").orElseThrow();
    }

    public String evaluate(String source) {
        return ask("evaluate", Message.empty()
                .with("expression", source).with("frameId", 1).with("context", "repl")).text("result").orElseThrow();
    }

    public void awaitWentOn() {
        awaitEvent("continued");
    }

    public int awaitEnd() {
        int status = awaitEvent("exited").number("exitCode").orElseThrow();
        awaitEvent("terminated");
        return status;
    }

    public void awaitOver() {
        awaitEvent("terminated");
    }

    public void awaitConnectionEnded() {
        awaitEvent(CONNECTION_ENDED);
    }

    public String awaitPrinted(String part) {
        while (printed.indexOf(part) < 0) {
            Message event = takeEvent();
            assertThat(COME_AT_ANY_TIME).as("while waiting for " + part + " to be printed, after " + printed)
                    .contains(event.text("event").orElseThrow());
        }
        return printed.toString();
    }

    public String takePrinted() {
        synchronized (printed) {
            String taken = printed.toString();
            printed.setLength(0);
            return taken;
        }
    }

    public void leave(boolean endingTheApp) {
        ask("disconnect", Message.empty().with("terminateDebuggee", endingTheApp));
    }

    public void vanish() throws IOException {
        leaving.close();
    }

    List<String> listArrivals() {
        return arrived;
    }

    String everythingPrinted() {
        return printed.toString();
    }
}
