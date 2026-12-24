package org.jebol.ios;

import org.jebol.domain.host.PausePort;

import java.util.Optional;

final class NativePause implements PausePort {

    private static final int SLICE = 10;

    private final NativeSockets sockets;
    private final Runnable hearFirings;
    private Runnable escape = () -> { };
    private Runnable hearEditor = () -> { };
    private boolean escaped;

    NativePause(NativeSockets sockets, Runnable hearFirings) {
        this.sockets = sockets;
        this.hearFirings = hearFirings;
    }

    void whenEscaping(Runnable action) {
        escape = action;
    }

    void whenPausing(Runnable hearing) {
        hearEditor = hearing;
    }

    boolean awaitTold() {
        while (!NativeBridge.shouldStop()) {
            if (NativeBridge.wasDebuggerTold()) {
                return true;
            }
            NativeBridge.pause(SLICE);
            hearEverything();
        }
        return false;
    }

    @Override
    public boolean pauseFor(long milliseconds) {
        long deadline = System.nanoTime() + milliseconds * 1_000_000;
        long remaining = milliseconds;
        while (remaining > 0) {
            boolean elapsed = NativeBridge.pause((int) Math.min(SLICE, remaining));
            boolean socketsReported = hearEverything();
            hearEditor.run();
            if (!elapsed || socketsReported || NativeBridge.shouldStop()) {
                break;
            }
            remaining = (deadline - System.nanoTime() + 999_999) / 1_000_000;
        }
        return true;
    }

    Optional<byte[]> awaitAnswer(int question) {
        escaped = false;
        while (!NativeBridge.shouldStop() && !escaped) {
            int length = NativeBridge.answerLength(question);
            if (length >= 0) {
                return Optional.of(NativeBridge.takeAnswer(length));
            }
            NativeBridge.pause(SLICE);
            hearEverything();
            hearEditor.run();
        }
        NativeBridge.withdrawQuestion();
        return Optional.empty();
    }

    private boolean hearEverything() {
        NativeInterruptions.collectIfRequested();
        for (int kind; (kind = NativeBridge.nextEvent()) != 0;) {
            if (kind == NativeBridge.ESCAPE) {
                escaped = true;
                escape.run();
            }
        }
        hearFirings.run();
        return sockets.pollFor(0);
    }

    @Override
    public void wake() {
        NativeBridge.wake();
    }
}
