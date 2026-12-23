package org.jebol.adapter.host;

import java.io.IOException;

final class AcceptLoop {

    interface Accepting {

        void takeClient() throws IOException;
    }

    private static final long MILLISECONDS_BEFORE_NEXT_TRY = 100;

    private boolean closed;

    void run(Accepting accepting) {
        while (!isClosed()) {
            try {
                accepting.takeClient();
            } catch (IOException noHandleLeft) {
                awaitNextTry();
            }
        }
    }

    synchronized void close() {
        closed = true;
        notifyAll();
    }

    private synchronized boolean isClosed() {
        return closed;
    }

    private synchronized void awaitNextTry() {
        try {
            if (!closed) {
                wait(MILLISECONDS_BEFORE_NEXT_TRY);
            }
        } catch (InterruptedException interrupted) {
            closed = true;
            Thread.currentThread().interrupt();
        }
    }
}
