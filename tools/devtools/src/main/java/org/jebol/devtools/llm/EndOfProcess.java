package org.jebol.devtools.llm;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

record EndOfProcess(ProcessHandle process, CompletableFuture<ProcessHandle> end) {

    private static final int SECONDS_TO_END = 10;

    static EndOfProcess watch(ProcessHandle process) {
        return new EndOfProcess(process, process.onExit());
    }

    void request() {
        process.destroy();
    }

    void await() {
        try {
            end.get(SECONDS_TO_END, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException stillRunning) {
            process.destroyForcibly();
            end.join();
        }
    }
}
