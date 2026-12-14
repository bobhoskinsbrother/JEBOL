package org.jebol.ios;

import org.jebol.domain.host.PausePort;

public final class SlicedPause implements PausePort {

    @Override
    public boolean pauseFor(long milliseconds) {
        OneThread.sleep(milliseconds);
        return true;
    }
}
