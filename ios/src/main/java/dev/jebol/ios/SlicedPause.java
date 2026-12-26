package dev.jebol.ios;

import dev.jebol.domain.host.PausePort;

public final class SlicedPause implements PausePort {

    private final NativeSockets sockets;

    SlicedPause(NativeSockets sockets) {
        this.sockets = sockets;
    }

    @Override
    public boolean pauseFor(long milliseconds) {
        sockets.pollFor((int) Math.min(milliseconds, Integer.MAX_VALUE));
        return true;
    }
}
