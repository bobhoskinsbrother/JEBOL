package org.jebol.domain.host;

import java.util.Comparator;
import java.util.List;

public record CameraMode(FrameSize size, double rate) {

    public static final FrameSize SIZE_UNLESS_ASKED = new FrameSize(1280, 720);
    public static final double RATE_UNLESS_ASKED = 30;

    public static CameraMode chooseNearest(List<CameraMode> modes, CameraRequest asked) {
        if (modes.isEmpty()) {
            throw new IllegalArgumentException("a camera with no modes has nothing to choose from");
        }
        FrameSize wantedSize = asked.size().orElse(SIZE_UNLESS_ASKED);
        double wantedRate = asked.rate().orElse(RATE_UNLESS_ASKED);
        FrameSize size = modes.stream()
                .map(CameraMode::size)
                .min(Comparator.<FrameSize>comparingLong(each -> Math.abs(each.area() - wantedSize.area()))
                        .thenComparingInt(each -> Math.abs(each.width() - wantedSize.width())))
                .orElseThrow();
        return modes.stream()
                .filter(mode -> mode.size().equals(size))
                .min(Comparator.<CameraMode>comparingDouble(mode -> Math.abs(mode.rate() - wantedRate))
                        .thenComparing(Comparator.comparingDouble(CameraMode::rate).reversed()))
                .orElseThrow();
    }
}
