package org.jebol.ios;

import org.jebol.domain.host.PausePort;

final class NativePause implements PausePort {

    private Runnable escape = () -> { };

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
            if (!elapsed || NativeBridge.shouldStop()) {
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
