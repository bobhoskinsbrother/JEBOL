package org.jebol.ios;

import org.jebol.domain.host.PausePort;

final class NativePause implements PausePort {

    private final NativeSockets sockets;
    private final Runnable hearFirings;
    private Runnable escape = () -> { };

    NativePause(NativeSockets sockets, Runnable hearFirings) {
        this.sockets = sockets;
        this.hearFirings = hearFirings;
    }

    void whenEscaping(Runnable action) {
        escape = action;
    }

    @Override
    public boolean pauseFor(long milliseconds) {
        long deadline = System.nanoTime() + milliseconds * 1_000_000;
        long remaining = milliseconds;
        while (remaining > 0) {
            boolean elapsed = NativeBridge.pause((int) Math.min(10, remaining));
            NativeInterruptions.collectIfRequested();
            for (int kind; (kind = NativeBridge.nextEvent()) != 0;) {
                if (kind == NativeBridge.ESCAPE) {
                    escape.run();
                }
            }
            hearFirings.run();
            boolean socketsReported = sockets.pollFor(0);
            if (!elapsed || socketsReported || NativeBridge.shouldStop()) {
                break;
            }
            remaining = (deadline - System.nanoTime() + 999_999) / 1_000_000;
        }
        return true;
    }

    @Override
    public void wake() {
        NativeBridge.wake();
    }
}
