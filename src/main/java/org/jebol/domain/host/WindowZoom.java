package org.jebol.domain.host;

public record WindowZoom(double factor, double panAcross, double panDown) {

    public static final WindowZoom NONE = new WindowZoom(1.0, 0, 0);

    private static final double MOST = 5.0;

    public WindowZoom zoomedBy(double by, int fromAcross, int fromDown, int toAcross, int toDown,
                               ShownWindow frame) {
        double underAcross = panAcross + (fromAcross - frame.across()) / factor;
        double underDown = panDown + (fromDown - frame.down()) / factor;
        double next = Math.clamp(factor * by, 1.0, MOST);
        if (next == 1.0) {
            return NONE;
        }
        double nextAcross = underAcross - (toAcross - frame.across()) / next;
        double nextDown = underDown - (toDown - frame.down()) / next;
        return new WindowZoom(next,
                Math.clamp(nextAcross, 0, frame.wide() * (1 - 1 / next)),
                Math.clamp(nextDown, 0, frame.high() * (1 - 1 / next)));
    }

    public boolean isZoomed() {
        return factor != 1.0;
    }
}
