package dev.jebol.domain.host;

public record PointerReport(PointerChange change, int pointer, long atMillis, double across, double down,
                            PointerButton button, boolean byTouch, boolean control, boolean shift) {
}
