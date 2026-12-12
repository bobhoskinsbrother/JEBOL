package org.jebol.adapter.host;

import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.host.ScreenReport;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.OnEachTarget.elsewhere;
import static org.jebol.testing.OnEachTarget.expected;
import static org.jebol.testing.OnEachTarget.on;

class MacTrackpadTest {

    @Test
    @DisplayName("a magnification of a tenth is a zoom by 1.1 where the pointer is, with no flag")
    void aMagnificationIsAZoom() {
        assertThat(MacTrackpad.zoomed(0.1, 40, 50))
                .isEqualTo(new ScreenReport(ScreenEventType.ZOOM, new ScreenEventDetail.Gestured(40, 50, 1.1, Set.of())));
    }

    @Test
    @DisplayName("a magnification below nothing zooms out")
    void aNegativeMagnificationZoomsOut() {
        assertThat(((ScreenEventDetail.Gestured) MacTrackpad.zoomed(-0.25, 0, 0).detail()).amount()).isEqualTo(0.75);
    }

    @Test
    @DisplayName("a rotation the Mac counts anticlockwise is a rotate the other way, as two fingers count clockwise")
    void aRotationIsClockwise() {
        assertThat(MacTrackpad.rotated(15.0, 40, 50))
                .isEqualTo(new ScreenReport(ScreenEventType.ROTATE, new ScreenEventDetail.Gestured(40, 50, -15.0, Set.of())));
    }

    @Test
    @DisplayName("fingers moving right go back and left forward, as Safari's do, which the JDK names the other way round, and up or down nowhere")
    void aSwipeGoesBackOrForward() {
        assertThat(MacTrackpad.swiped("swipedLeft")).contains(ScreenEventType.BACK);
        assertThat(MacTrackpad.swiped("swipedRight")).contains(ScreenEventType.FORWARD);
        assertThat(MacTrackpad.swiped("swipedUp")).isEmpty();
        assertThat(MacTrackpad.swiped("swipedDown")).isEmpty();
    }

    @Test
    @RunsOn(value = TestTarget.DESKTOP_MAC, because = "only a Mac's JDK has com.apple.eawt.event")
    @DisplayName("on a Mac a window's pane is given to the JDK's gesture handler")
    void aPaneIsGivenToTheGestureHandler() {
        JPanel pane = new JPanel();

        MacTrackpad.listenTo(pane, heard -> { }, at -> at, direction -> { });

        assertThat(pane.getClientProperty("com.apple.eawt.event.internalGestureHandler")).isNotNull();
    }

    @Test
    @DisplayName("the Mac's gesture classes are reached on a Mac, given the export, and nowhere else")
    void reachedOnAMacAlone() {
        assertThat(MacTrackpad.isAvailable()).isEqualTo(expected(on(TestTarget.DESKTOP_MAC, true), elsewhere(false)));
    }
}
