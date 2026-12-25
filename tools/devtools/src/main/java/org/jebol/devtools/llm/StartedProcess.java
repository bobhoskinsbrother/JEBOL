package org.jebol.devtools.llm;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

record StartedProcess(Process process) implements AutoCloseable {

    private static final int SECONDS_TO_END = 10;

    static StartedProcess from(ProcessBuilder starting) {
        try {
            return new StartedProcess(starting.start());
        } catch (IOException unstarted) {
            throw new ToolFailed("Java could not be started: " + unstarted.getMessage());
        }
    }

    String readToEnd(Duration longest) throws TimeoutException {
        CompletableFuture<String> read = CompletableFuture.supplyAsync(this::readAll);
        try {
            return read.get(longest.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException | ExecutionException unread) {
            throw new ToolFailed("what the process printed could not be read: " + unread.getMessage());
        }
    }

    private String readAll() {
        try {
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ended) {
            return "";
        }
    }

    @Override
    public void close() {
        List<ProcessHandle> all = Stream.concat(Stream.of(process.toHandle()), process.descendants()).toList();
        all.forEach(ProcessHandle::destroy);
        all.forEach(StartedProcess::awaitEnd);
    }

    private static void awaitEnd(ProcessHandle each) {
        try {
            each.onExit().get(SECONDS_TO_END, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException stillRunning) {
            each.destroyForcibly();
            each.onExit().join();
        }
    }
}
