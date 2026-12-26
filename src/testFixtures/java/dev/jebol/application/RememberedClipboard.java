package dev.jebol.application;

import dev.jebol.domain.host.ClipboardPort;

import java.util.Optional;

public final class RememberedClipboard implements ClipboardPort {

    private String held;

    public RememberedClipboard(String held) {
        this.held = held;
    }

    public String held() {
        return held;
    }

    public void hold(String text) {
        held = text;
    }

    @Override
    public Optional<String> read() {
        return Optional.of(held);
    }

    @Override
    public boolean write(String text) {
        held = text;
        return true;
    }
}
