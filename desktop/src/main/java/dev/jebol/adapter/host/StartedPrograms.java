package dev.jebol.adapter.host;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

public final class StartedPrograms {

    private static final int SECONDS_TO_END_IN = 3;

    private final Set<ProcessHandle> running = ConcurrentHashMap.newKeySet();

    void add(ProcessHandle program) {
        running.add(program);
        program.onExit().thenAccept(running::remove);
    }

    public void endAll() {
        List<ProcessHandle> ending = running.stream()
                .flatMap(program -> Stream.concat(program.descendants(), Stream.of(program))).toList();
        ending.forEach(ProcessHandle::destroy);
        if (!haveEnded(ending)) {
            ending.forEach(ProcessHandle::destroyForcibly);
            haveEnded(ending);
        }
    }

    private static boolean haveEnded(List<ProcessHandle> programs) {
        try {
            CompletableFuture.allOf(programs.stream().map(ProcessHandle::onExit).toArray(CompletableFuture[]::new))
                    .orTimeout(SECONDS_TO_END_IN, TimeUnit.SECONDS).join();
            return true;
        } catch (CompletionException late) {
            return false;
        }
    }
}
