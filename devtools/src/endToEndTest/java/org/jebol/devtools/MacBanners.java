package org.jebol.devtools;

final class MacBanners implements DesktopBanners {

    private static final String NOTIFICATION_CENTRE = "NotificationCenter";

    @Override
    public Watching watchFor(String text) throws Exception {
        MacAccessibility.Pressing pressing = MacAccessibility.in(NOTIFICATION_CENTRE)
                .startPressingContainingWhenTold(text, PATIENCE);
        return () -> {
            pressing.go();
            return pressing.pressed().what();
        };
    }

    @Override
    public void close() {
    }
}
