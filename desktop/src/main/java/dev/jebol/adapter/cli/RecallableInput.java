package dev.jebol.adapter.cli;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

final class RecallableInput extends InputStream {

    private static final int ENDED = -1;
    private static final int READ_SIZE = 32 * 1024;

    private final InputStream typed;
    private byte[] arrived = new byte[0];
    private boolean underway;
    private boolean ended;
    private boolean recalled;

    RecallableInput(InputStream typed) {
        this.typed = typed;
    }

    synchronized void recall() {
        recalled = true;
        notifyAll();
    }

    synchronized void resume() {
        recalled = false;
    }

    synchronized boolean isRecalled() {
        return recalled;
    }

    @Override
    public int read() {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? ENDED : one[0] & 0xFF;
    }

    @Override
    public synchronized int read(byte[] into, int offset, int length) {
        if (length == 0) {
            return 0;
        }
        while (arrived.length == 0 && !ended && !recalled) {
            startReading();
            try {
                wait();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return ENDED;
            }
        }
        if (recalled || arrived.length == 0) {
            return ENDED;
        }
        int taken = Math.min(length, arrived.length);
        System.arraycopy(arrived, 0, into, offset, taken);
        arrived = Arrays.copyOfRange(arrived, taken, arrived.length);
        return taken;
    }

    @Override
    public synchronized int available() throws IOException {
        if (arrived.length > 0) {
            return arrived.length;
        }
        return underway || ended ? 0 : typed.available();
    }

    private void startReading() {
        if (!underway) {
            underway = true;
            Thread.ofPlatform().daemon().name("jebol-reading-what-is-typed").start(this::readOnce);
        }
    }

    private void readOnce() {
        byte[] read = new byte[READ_SIZE];
        int length = readTyped(read);
        synchronized (this) {
            underway = false;
            if (length < 0) {
                ended = true;
            } else {
                arrived = Arrays.copyOf(read, length);
            }
            notifyAll();
        }
    }

    private int readTyped(byte[] into) {
        try {
            return typed.read(into, 0, into.length);
        } catch (IOException gone) {
            return ENDED;
        }
    }
}
