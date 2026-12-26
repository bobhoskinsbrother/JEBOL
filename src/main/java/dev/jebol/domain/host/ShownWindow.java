package dev.jebol.domain.host;

import dev.jebol.domain.render.ClipRectangle;
import dev.jebol.domain.render.Transform;
import dev.jebol.domain.value.PairValue;

public record ShownWindow(int across, int down, double scale, int wide, int high, WindowZoom zoom) {

    public ShownWindow(int across, int down, double scale, int wide, int high) {
        this(across, down, scale, wide, high, WindowZoom.NONE);
    }

    public static ShownWindow of(PairValue space, PairValue size, PairValue offset, int raisedBy) {
        double spaceWide = space.x();
        double spaceHigh = space.y();
        double ownWide = size.x();
        double ownHigh = size.y();
        if (ownWide > spaceWide || ownHigh > spaceHigh) {
            double scale = Math.min(spaceWide / ownWide, spaceHigh / ownHigh);
            return new ShownWindow(0, -raisedBy, scale,
                    (int) Math.floor(ownWide * scale), (int) Math.floor(ownHigh * scale));
        }
        int across = (int) Math.round(Math.clamp(offset.x(), 0, spaceWide - ownWide));
        int down = (int) Math.round(Math.clamp(offset.y(), 0, spaceHigh - ownHigh));
        return new ShownWindow(across, down - raisedBy, 1.0,
                (int) Math.round(ownWide), (int) Math.round(ownHigh));
    }

    public ShownWindow withZoom(WindowZoom given) {
        return new ShownWindow(across, down, scale, wide, high, given);
    }

    public boolean covers(int pointerAcross, int pointerDown) {
        return pointerAcross >= across && pointerAcross < across + wide
                && pointerDown >= down && pointerDown < down + high;
    }

    public int[] mapBack(int pointerAcross, int pointerDown) {
        return new int[] {
                (int) Math.round(((pointerAcross - across) / zoom.factor() + zoom.panAcross()) / scale),
                (int) Math.round(((pointerDown - down) / zoom.factor() + zoom.panDown()) / scale)};
    }

    public int[] mapForward(double windowAcross, double windowDown) {
        return new int[] {
                (int) Math.round(across + (windowAcross * scale - zoom.panAcross()) * zoom.factor()),
                (int) Math.round(down + (windowDown * scale - zoom.panDown()) * zoom.factor())};
    }

    public Transform asTransform() {
        return Transform.moveBy(across - zoom.panAcross() * zoom.factor(), down - zoom.panDown() * zoom.factor())
                .combineWith(Transform.scaleBy(scale * zoom.factor(), scale * zoom.factor()));
    }

    public ClipRectangle frame() {
        return new ClipRectangle(across, down, wide, high);
    }
}
