package org.jebol.domain.host;

public record DoublePressRule(long windowMilliseconds, double touchSlop, double doublePressSlop) {

    private static final long PAGE_WINDOW_MILLISECONDS = 500;
    private static final double PAGE_TOUCH_SLOP = 8;
    private static final double PAGE_DOUBLE_PRESS_SLOP = 100;

    public static DoublePressRule onThePage() {
        return new DoublePressRule(PAGE_WINDOW_MILLISECONDS, PAGE_TOUCH_SLOP, PAGE_DOUBLE_PRESS_SLOP);
    }
}
