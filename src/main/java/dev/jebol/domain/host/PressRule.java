package dev.jebol.domain.host;

public record PressRule(long doublePressMilliseconds, double touchSlop, double doublePressSlop,
                        long longPressMilliseconds) {

    private static final long PAGE_DOUBLE_PRESS_MILLISECONDS = 500;
    private static final double PAGE_TOUCH_SLOP = 8;
    private static final double PAGE_DOUBLE_PRESS_SLOP = 100;
    private static final long PAGE_LONG_PRESS_MILLISECONDS = 500;

    public static PressRule onThePage() {
        return new PressRule(PAGE_DOUBLE_PRESS_MILLISECONDS, PAGE_TOUCH_SLOP, PAGE_DOUBLE_PRESS_SLOP,
                PAGE_LONG_PRESS_MILLISECONDS);
    }
}
