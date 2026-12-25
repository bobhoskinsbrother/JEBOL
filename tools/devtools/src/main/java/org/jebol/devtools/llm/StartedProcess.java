package org.jebol.devtools.llm;

import java.io.IOException;
import java.util.List;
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
