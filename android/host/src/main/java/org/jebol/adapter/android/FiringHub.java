package org.jebol.adapter.android;

import org.jebol.domain.host.Fired;

import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

public final class FiringHub {

    private static final ConcurrentLinkedQueue<Fired> FIRED = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger RUNNING_APPS = new AtomicInteger();

    private FiringHub() {
    }

    public static void deliver(Fired fired) {
        FIRED.add(fired);
    }

    public static Optional<Fired> take() {
        return Optional.ofNullable(FIRED.poll());
    }

    public static boolean isAnAppRunning() {
        return RUNNING_APPS.get() > 0;
    }

    public static void appStarted() {
        RUNNING_APPS.incrementAndGet();
    }

    public static void appStopped() {
        RUNNING_APPS.decrementAndGet();
    }
}
