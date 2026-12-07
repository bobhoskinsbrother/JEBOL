package org.jebol.domain.host;

public interface NotificationPort {

    void show(Notification notification);

    void takeBack(String key);

    void hear(NotificationAnswers answers);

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

    static NotificationPort none() {
        return new NotificationPort() {

            @Override
            public void show(Notification notification) {
                throw refuse();
            }

            @Override
            public void takeBack(String key) {
            }

            @Override
            public void hear(NotificationAnswers answers) {
            }

            private Unreachable refuse() {
                return new Unreachable("this interpreter was given no notifications to show");
            }
        };
    }
}
