package org.jebol.devtools;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

interface DesktopBanners extends AutoCloseable {

    Duration PATIENCE = Duration.ofSeconds(3);
    Duration BETWEEN_LOOKS = Duration.ofMillis(100);

    interface Watching {

        String pressAndRead() throws Exception;
    }

    Watching watchFor(String text) throws Exception;

    @Override
    void close();

    static <T> T awaitSeen(Supplier<String> what, Supplier<Optional<T>> look) {
        long giveUpAt = System.nanoTime() + PATIENCE.toNanos();
        while (System.nanoTime() < giveUpAt) {
            Optional<T> seen = look.get();
            if (seen.isPresent()) {
                return seen.get();
            }
            LockSupport.parkNanos(BETWEEN_LOOKS.toNanos());
        }
        throw new AssertionError(what.get() + " was not seen within " + PATIENCE);
    }
}
