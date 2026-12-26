package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.debug.dap.MessageStream;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class DebuggerLine {

    static final Duration LONGEST_ANSWER = Duration.ofSeconds(60);

    private static final String LOST = "the app's process has ended";

    private final MessageStream stream;
    private final Debuggee debuggee;
    private final Map<Integer, CompletableFuture<Message>> unanswered = new ConcurrentHashMap<>();
    private volatile boolean isLost;
    private int asked;

    DebuggerLine(InputStream arriving, OutputStream leaving, Debuggee debuggee) {
        this.stream = new MessageStream(arriving, leaving);
        this.debuggee = debuggee;
        Thread.ofPlatform().daemon().name("jebol-debugger-line").start(this::hear);
    }

    private void hear() {
        try {
            for (Optional<Message> next = stream.read(); next.isPresent(); next = stream.read()) {
                hear(next.get());
            }
        } catch (IOException closed) {
            debuggee.tellLost();
        }
        isLost = true;
        unanswered.values().forEach(each -> each.completeExceptionally(new ToolFailed(LOST)));
        debuggee.tellLost();
    }

    private void hear(Message message) {
        if (message.text("type").equals(Optional.of("response"))) {
            Optional.ofNullable(unanswered.remove(message.number("request_seq").orElse(0)))
                    .ifPresent(answer -> answer.complete(message));
        } else {
            debuggee.hear(message.text("event").orElse(""), message.part("body"));
        }
    }

    Message ask(String command) {
        return ask(command, Message.empty());
    }

    Message ask(String command, Message arguments) {
        try {
            return ask(command, arguments, LONGEST_ANSWER);
        } catch (TimeoutException unansweredInTime) {
            throw new ToolFailed("the app did not answer in " + LONGEST_ANSWER.toSeconds()
                    + " seconds. It may be busy: resume with pause stops it, and stop_app ends it.");
        }
    }

    Message ask(String command, Message arguments, Duration longest) throws TimeoutException {
        Message answer = await(send(command, arguments), longest);
        if (!answer.isSet("success")) {
            throw new ToolFailed(answer.text("message").orElse(command + " was refused"));
        }
        return answer.part("body");
    }

    static Optional<Message> readIfGiven(CompletableFuture<Message> answered) {
        return answered.isCompletedExceptionally() ? Optional.empty()
                : Optional.of(answered.join()).filter(answer -> answer.isSet("success"))
                        .map(answer -> answer.part("body"));
    }

    synchronized CompletableFuture<Message> send(String command, Message arguments) {
        asked++;
        CompletableFuture<Message> answer = new CompletableFuture<>();
        unanswered.put(asked, answer);
        if (isLost) {
            answer.completeExceptionally(new ToolFailed(LOST));
        }
        stream.send(Message.empty().with("type", "request").with("seq", asked)
                .with("command", command).with("arguments", arguments).write());
        return answer;
    }

    private static Message await(CompletableFuture<Message> answer, Duration longest) throws TimeoutException {
        try {
            return answer.get(longest.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new ToolFailed("cancelled");
        } catch (ExecutionException failed) {
            throw new ToolFailed(failed.getCause().getMessage());
        }
    }
}
