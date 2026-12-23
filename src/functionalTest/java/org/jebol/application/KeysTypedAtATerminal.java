package org.jebol.application;

import org.jebol.domain.host.ConsoleKey;
import org.jebol.domain.host.ConsolePort;

import java.util.Optional;

record KeysTypedAtATerminal(StringBuilder waiting) implements ConsolePort {

    KeysTypedAtATerminal(String keys) {
        this(new StringBuilder(keys));
    }

    @Override
    public String readLine() {
        return "";
    }

    @Override
    public String readHiddenLine() {
        return "";
    }

    @Override
    public Optional<ConsoleKey> readKey() {
        if (waiting.length() == 0) {
            return Optional.empty();
        }
        char next = waiting.charAt(0);
        waiting.deleteCharAt(0);
        return Optional.of(new ConsoleKey(next, 0, false, false, false));
    }

    @Override
    public boolean isATerminal() {
        return true;
    }
}
