package dev.jebol.domain.host;

public record HeldKeys(boolean control, boolean shift) {

    public static final HeldKeys NONE = new HeldKeys(false, false);
}
