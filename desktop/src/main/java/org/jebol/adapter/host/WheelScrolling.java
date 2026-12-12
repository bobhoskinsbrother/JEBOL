package org.jebol.adapter.host;

import org.jebol.domain.host.ScreenEventType;

import java.awt.event.InputEvent;
import java.util.Optional;

final class WheelScrolling {

    private static final int LINE_SCROLL_PIXELS = 30;
    private static final int PAGE_SCROLL_PIXELS = 10;
    private static final double ZOOM_A_NOTCH = 1.25;

    private double turned;

    static boolean zoomsWith(int modifiersEx) {
        return (modifiersEx & InputEvent.CTRL_DOWN_MASK) != 0 && (modifiersEx & InputEvent.SHIFT_DOWN_MASK) == 0;
    }

    static double zoomFor(double wheelRotation) {
        return Math.pow(ZOOM_A_NOTCH, -wheelRotation);
    }

    Optional<Turning> take(double wheelRotation, int modifiersEx, boolean scrollsByBlock) {
        if ((modifiersEx & InputEvent.SHIFT_DOWN_MASK) != 0) {
            return Optional.empty();
        }
        return take(wheelRotation, (modifiersEx & InputEvent.CTRL_DOWN_MASK) != 0 || scrollsByBlock);
    }

    Optional<Turning> take(double wheelRotation, boolean wholePage) {
        turned += wheelRotation;
        int whole = (int) turned;
        if (whole == 0) {
            return Optional.empty();
        }
        turned -= whole;
        return Optional.of(new Turning(
                wholePage ? ScreenEventType.SCROLL_PAGE : ScreenEventType.SCROLL_LINE,
                -whole * (wholePage ? PAGE_SCROLL_PIXELS : LINE_SCROLL_PIXELS)));
    }

    record Turning(ScreenEventType kind, int amount) {
    }
}
