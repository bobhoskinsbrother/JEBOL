package dev.jebol.devtools.llm;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

record StartedProcess(Process process) implements AutoCloseable {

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
        List<EndOfProcess> endsOfDescendants = process.descendants().map(EndOfProcess::watch).toList();
        process.destroy();
        endsOfDescendants.forEach(EndOfProcess::request);
        awaitOwnEnd();
        endsOfDescendants.forEach(EndOfProcess::await);
    }

    private void awaitOwnEnd() {
        try {
            if (!process.waitFor(EndOfProcess.SECONDS_TO_END, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
            process.waitFor();
        } catch (InterruptedException stopped) {
            process.destroyForcibly().onExit().join();
            Thread.currentThread().interrupt();
        }
    }
}
