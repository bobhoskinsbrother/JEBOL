package org.jebol.debug;

import java.util.Optional;

public record Stop(Reason reason, Optional<String> text) {

    public enum Reason {
        ENTRY,
        BREAKPOINT,
        STEP,
        PAUSE,
        ERROR
    }

    static Stop at(Reason reason) {
        return new Stop(reason, Optional.empty());
    }
}
