package org.jebol.domain.host;

import java.time.Duration;
import java.util.Optional;
import java.util.function.LongSupplier;

public final class NewestFrame {

    public static final class TimedOut extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public TimedOut() {
            super("no frame came in time", null, false, false);
        }
    }

    private final long settlingNanoseconds;
    private final LongSupplier nanoClock;
    private CameraFrame newest;
    private CameraFrame settled;
    private long firstArrived;
    private int waiting;

    public NewestFrame(Duration settling, LongSupplier nanoClock) {
        this.settlingNanoseconds = settling.toNanos();
        this.nanoClock = nanoClock;
    }

    public synchronized void offer(CameraFrame frame) {
        long now = nanoClock.getAsLong();
        if (newest == null) {
            firstArrived = now;
        }
        newest = frame;
        if (settled == null && now - firstArrived >= settlingNanoseconds) {
            settled = frame;
        }
        notifyAll();
    }

    public synchronized Optional<CameraFrame> newest() {
        return Optional.ofNullable(newest);
    }

    public synchronized CameraFrame awaitSettled(Duration timeout) {
        waitUntil(timeout, () -> settled != null);
        if (settled != null) {
            return settled;
        }
        return takeNewestOrTimeOut();
    }

    public synchronized CameraFrame awaitAny(Duration timeout) {
        waitUntil(timeout, () -> newest != null);
        return takeNewestOrTimeOut();
    }

    synchronized void awaitSomeoneWaiting() throws InterruptedException {
        while (waiting == 0) {
            wait();
        }
    }

    private CameraFrame takeNewestOrTimeOut() {
        if (newest == null) {
            throw new TimedOut();
        }
        return newest;
    }

    private void waitUntil(Duration timeout, Ready ready) {
        long deadline = nanoClock.getAsLong() + timeout.toNanos();
        waiting++;
        notifyAll();
        try {
            long left;
            while (!ready.isReady() && (left = deadline - nanoClock.getAsLong()) > 0) {
                wait(Math.max(1, Duration.ofNanos(left).toMillis()));
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            waiting--;
        }
    }

    @FunctionalInterface
    private interface Ready {
        boolean isReady();
    }
}
