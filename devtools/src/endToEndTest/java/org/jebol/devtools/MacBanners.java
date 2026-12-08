package org.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

final class MacBanners implements DesktopBanners {

    private static final String NOTIFICATION_CENTRE = "NotificationCenter";

    private final List<MacAccessibility.Pressing> started = new ArrayList<>();

    @Override
    public Watching watchFor(String text) throws Exception {
        MacAccessibility.Pressing pressing = MacAccessibility.in(NOTIFICATION_CENTRE)
                .startPressingContainingWhenTold(text, PATIENCE);
        started.add(pressing);
        return () -> {
            pressing.go();
            return pressing.pressed().what();
        };
    }

    @Override
    public void close() {
        started.forEach(MacBanners::abandon);
    }

    private static void abandon(MacAccessibility.Pressing pressing) {
        try {
            pressing.abandonIfUnfinished();
        } catch (IOException unremoved) {
            throw new UncheckedIOException(unremoved);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
