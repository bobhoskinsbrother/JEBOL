package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WindowZoomTest {

    private static final ShownWindow FRAME = new ShownWindow(100, 50, 1.0, 400, 300);

    private static ShownWindow zoomed(WindowZoom zoom) {
        return FRAME.withZoom(zoom);
    }

    @Test
    @DisplayName("unzoomed, a window is shown as it was")
    void unzoomedIsAsItWas() {
        assertThat(zoomed(WindowZoom.NONE).mapBack(150, 80)).containsExactly(50, 30);
    }

    @Test
    @DisplayName("zoomed by two about a point, that point stays where it was")
    void theCentreStaysPut() {
        WindowZoom twice = WindowZoom.NONE.zoomedBy(2.0, 300, 200, 300, 200, FRAME);

        assertThat(zoomed(twice).mapBack(300, 200)).containsExactly(200, 150);
    }

    @Test
    @DisplayName("zoomed by two, a place half as far from the centre on the window is under the finger")
    void aPlaceIsHalfAsFar() {
        WindowZoom twice = WindowZoom.NONE.zoomedBy(2.0, 300, 200, 300, 200, FRAME);

        assertThat(zoomed(twice).mapBack(340, 260)).containsExactly(220, 180);
    }

    @Test
    @DisplayName("a place in the window maps forward to where it is shown, and back again")
    void mapsForwardAndBack() {
        ShownWindow twice = zoomed(WindowZoom.NONE.zoomedBy(2.0, 300, 200, 300, 200, FRAME));

        assertThat(twice.mapForward(220, 180)).containsExactly(340, 260);
        assertThat(twice.mapBack(340, 260)).containsExactly(220, 180);
    }

    @Test
    @DisplayName("is never more than five times")
    void neverMoreThanFive() {
        WindowZoom far = WindowZoom.NONE.zoomedBy(4.0, 300, 200, 300, 200, FRAME)
                .zoomedBy(4.0, 300, 200, 300, 200, FRAME);

        assertThat(far.factor()).isEqualTo(5.0);
    }

    @Test
    @DisplayName("zoomed out back to one or less, is no zoom")
    void backToOneIsNone() {
        WindowZoom out = WindowZoom.NONE.zoomedBy(2.0, 300, 200, 300, 200, FRAME)
                .zoomedBy(0.25, 300, 200, 300, 200, FRAME);

        assertThat(out).isEqualTo(WindowZoom.NONE);
    }

    @Test
    @DisplayName("the centre moving pans: the place under the last centre goes under the new one")
    void theCentreMovingPans() {
        WindowZoom twice = WindowZoom.NONE.zoomedBy(2.0, 300, 200, 300, 200, FRAME)
                .zoomedBy(1.0, 300, 200, 280, 180, FRAME);

        assertThat(zoomed(twice).mapBack(280, 180)).containsExactly(200, 150);
    }

    @Test
    @DisplayName("never pans past the window's edge, so the frame is always full of the window")
    void neverPansPastTheEdge() {
        WindowZoom twice = WindowZoom.NONE.zoomedBy(2.0, 110, 60, 110, 60, FRAME)
                .zoomedBy(1.0, 110, 60, 300, 300, FRAME);

        assertThat(zoomed(twice).mapBack(100, 50)).containsExactly(0, 0);
    }

    @Test
    @DisplayName("is still hit only inside its frame")
    void hitOnlyInsideItsFrame() {
        ShownWindow twice = zoomed(WindowZoom.NONE.zoomedBy(2.0, 300, 200, 300, 200, FRAME));

        assertThat(twice.covers(499, 349)).isTrue();
        assertThat(twice.covers(500, 200)).isFalse();
        assertThat(twice.covers(99, 200)).isFalse();
    }

    @Test
    @DisplayName("and a window scaled to fit its space zooms on top of that scale")
    void zoomsOnTopOfItsScale() {
        ShownWindow halved = new ShownWindow(0, 0, 0.5, 200, 150);
        ShownWindow twice = halved.withZoom(WindowZoom.NONE.zoomedBy(2.0, 0, 0, 0, 0, halved));

        assertThat(twice.mapBack(100, 100)).containsExactly(100, 100);
    }
}
