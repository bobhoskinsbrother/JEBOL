package org.jebol.adapter.web;

import org.jebol.domain.host.PausePort;

public final class PageListeningPause implements PausePort {

    private final PausePort pausing;
    private final Runnable takePagesMessages;

    public PageListeningPause(PausePort pausing, Runnable takePagesMessages) {
        this.pausing = pausing;
        this.takePagesMessages = takePagesMessages;
    }

    @Override
    public boolean pauseFor(long milliseconds) {
        boolean whole = pausing.pauseFor(milliseconds);
        takePagesMessages.run();
        return whole;
    }

    @Override
    public void wake() {
        pausing.wake();
    }
}
