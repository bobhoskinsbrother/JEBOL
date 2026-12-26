package dev.jebol.domain.host;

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
    private final Optional<PausePort> pause;
    private CameraFrame newest;
    private CameraFrame settled;
    private long firstArrived;
    private int waiting;

    public NewestFrame(Duration settling, LongSupplier nanoClock) {
        this(settling, nanoClock, Optional.empty());
    }

    private NewestFrame(Duration settling, LongSupplier nanoClock, Optional<PausePort> pause) {
        this.settlingNanoseconds = settling.toNanos();
        this.nanoClock = nanoClock;
        this.pause = pause;
    }

    public static NewestFrame throughPause(Duration settling, LongSupplier nanoClock, PausePort pause) {
        return new NewestFrame(settling, nanoClock, Optional.of(pause));
    }

    public void offer(CameraFrame frame) {
        synchronized (this) {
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
        pause.ifPresent(PausePort::wake);
    }

    public synchronized Optional<CameraFrame> newest() {
        return Optional.ofNullable(newest);
    }

    public CameraFrame awaitSettled(Duration timeout) {
        waitUntil(timeout, () -> settled != null);
        synchronized (this) {
            if (settled != null) {
                return settled;
            }
            return takeNewestOrTimeOut();
        }
    }

    public CameraFrame awaitAny(Duration timeout) {
        waitUntil(timeout, () -> newest != null);
        synchronized (this) {
            return takeNewestOrTimeOut();
        }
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
        if (pause.isPresent()) {
            pauseUntil(deadline, ready, pause.get());
        } else {
            waitOnMonitorUntil(deadline, ready);
        }
    }

    private void pauseUntil(long deadline, Ready ready, PausePort through) {
        long left;
        while ((left = millisecondsLeftUnlessReady(deadline, ready)) > 0) {
            if (!through.pauseFor(left)) {
                return;
            }
        }
    }

    private synchronized long millisecondsLeftUnlessReady(long deadline, Ready ready) {
        return ready.isReady() ? 0 : Math.max(0, Duration.ofNanos(deadline - nanoClock.getAsLong()).toMillis());
    }

    private synchronized void waitOnMonitorUntil(long deadline, Ready ready) {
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
