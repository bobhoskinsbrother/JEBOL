package dev.jebol.domain.eval.watch;

import dev.jebol.domain.value.ErrorValue;

public interface RunWatcher {

    default void listen() {
    }

    boolean stopsBefore(RunPoint point);

    default boolean stopsWhileWaiting(boolean isEndless) {
        return false;
    }

    boolean stopsAtError(ErrorValue raised, boolean isCaught);

    void hold(PausedRun run);

    void endHold();
}
