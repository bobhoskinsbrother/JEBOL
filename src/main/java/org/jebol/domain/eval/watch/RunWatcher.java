package org.jebol.domain.eval.watch;

import org.jebol.domain.value.ErrorValue;

public interface RunWatcher {

    default void listen() {
    }

    boolean stopsBefore(RunPoint point);

    boolean stopsAtError(ErrorValue raised, boolean isCaught);

    void hold(PausedRun run);

    void endHold();
}
