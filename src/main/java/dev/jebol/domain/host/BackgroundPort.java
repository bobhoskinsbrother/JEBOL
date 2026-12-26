package dev.jebol.domain.host;

import java.util.List;
import java.util.Optional;

public interface BackgroundPort {

    void keepRunning(String purpose);

    void stopKeepingRunning();

    Scheduled schedule(Firing firing);

    boolean cancel(String name);

    List<Scheduled> listScheduled();

    Optional<Fired> takeFired();

    default void finish(Fired done) {
    }

    default boolean canStillFire() {
        return false;
    }

    default Optional<String> scriptOf(Fired heard) {
        return listScheduled().stream()
                .map(Scheduled::firing)
                .filter(firing -> firing.name().equals(heard.name()))
                .map(Firing::script)
                .findFirst();
    }

    final class Unreachable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Unreachable(String because) {
            super(because, null, false, false);
        }
    }

    static BackgroundPort none() {
        return new BackgroundPort() {

            @Override
            public void keepRunning(String purpose) {
                throw refuse();
            }

            @Override
            public void stopKeepingRunning() {
                throw refuse();
            }

            @Override
            public Scheduled schedule(Firing firing) {
                throw refuse();
            }

            @Override
            public boolean cancel(String name) {
                throw refuse();
            }

            @Override
            public List<Scheduled> listScheduled() {
                throw refuse();
            }

            @Override
            public Optional<Fired> takeFired() {
                return Optional.empty();
            }

            private Unreachable refuse() {
                return new Unreachable("this interpreter was given nothing to keep it running or run it later");
            }
        };
    }
}
