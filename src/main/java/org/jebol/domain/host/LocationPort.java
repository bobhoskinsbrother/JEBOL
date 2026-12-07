package org.jebol.domain.host;

import java.time.Duration;

public interface LocationPort {

    Position read(LocationRequest asked, Duration timeout);

    LocationWatch watch(LocationRequest asked, LocationMoves moves);

    final class Unreachable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Unreachable(String because) {
            super(because, null, false, false);
        }
    }

    final class RefusedByUser extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public RefusedByUser() {
            super("the user refused", null, false, false);
        }
    }

    final class TimedOut extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public TimedOut() {
            super("no position came in time", null, false, false);
        }
    }

    static LocationPort none() {
        return new LocationPort() {

            @Override
            public Position read(LocationRequest asked, Duration timeout) {
                throw refuse();
            }

            @Override
            public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
                throw refuse();
            }

            private Unreachable refuse() {
                return new Unreachable("this interpreter was given no location to read");
            }
        };
    }
}
