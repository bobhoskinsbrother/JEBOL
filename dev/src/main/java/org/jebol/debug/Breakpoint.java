package org.jebol.debug;

import java.util.Optional;

public record Breakpoint(int line, Optional<String> condition, Optional<String> message) {

    public static final int NOWHERE = 0;

    public static Breakpoint at(int line) {
        return new Breakpoint(line, Optional.empty(), Optional.empty());
    }

    public Breakpoint onlyIf(String asked) {
        return new Breakpoint(line, Optional.of(asked), message);
    }

    public Breakpoint printing(String text) {
        return new Breakpoint(line, condition, Optional.of(text));
    }

    Breakpoint moveTo(int another) {
        return new Breakpoint(another, condition, message);
    }
}
