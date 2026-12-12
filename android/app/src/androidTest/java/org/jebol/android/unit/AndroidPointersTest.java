package org.jebol.android.unit;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.test.platform.app.InstrumentationRegistry;

import org.jebol.adapter.android.AndroidPointers;
import org.jebol.adapter.android.Density;
import org.jebol.domain.host.PointerButton;
import org.jebol.domain.host.PointerChange;
import org.jebol.domain.host.PointerFlag;
import org.jebol.domain.host.PointerPresses;
import org.jebol.domain.host.PointerReport;
import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.host.ScreenReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class AndroidPointersTest {

    private static final Density TWO_PIXELS_A_DP = new Density(2);

    private static MotionEvent motion(int action, long at, int toolType, int metaState, int buttonState,
                                      float[]... places) {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[places.length];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[places.length];
        for (int index = 0; index < places.length; index++) {
            properties[index] = new MotionEvent.PointerProperties();
            properties[index].id = index;
            properties[index].toolType = toolType;
            coords[index] = new MotionEvent.PointerCoords();
            coords[index].x = places[index][0];
            coords[index].y = places[index][1];
        }
        int source = toolType == MotionEvent.TOOL_TYPE_MOUSE ? InputDevice.SOURCE_MOUSE : InputDevice.SOURCE_TOUCHSCREEN;
        return MotionEvent.obtain(0, at, action, places.length, properties, coords, metaState, buttonState,
                1, 1, 0, 0, source, 0);
    }

    private static MotionEvent finger(int action, long at, float[]... places) {
        return motion(action, at, MotionEvent.TOOL_TYPE_FINGER, 0, 0, places);
    }

    private static float[] at(float across, float down) {
        return new float[] {across, down};
    }

    @Test
    @DisplayName("a finger touching is a main press by touch, at its place in dp and its time")
    void aFingerTouching() {
        assertThat(AndroidPointers.reportsFor(finger(MotionEvent.ACTION_DOWN, 1_000, at(20, 41)), TWO_PIXELS_A_DP))
                .containsExactly(new PointerReport(PointerChange.DOWN, 0, 1_000, 10, 20.5,
                        PointerButton.MAIN, true, false, false));
    }

    @Test
    @DisplayName("a second finger touching is reported with its own id")
    void aSecondFingerTouching() {
        int secondDown = MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT);

        assertThat(AndroidPointers.reportsFor(finger(secondDown, 1_000, at(20, 40), at(100, 200)), TWO_PIXELS_A_DP))
                .containsExactly(new PointerReport(PointerChange.DOWN, 1, 1_000, 50, 100,
                        PointerButton.MAIN, true, false, false));
    }

    @Test
    @DisplayName("a move reports every finger down")
    void aMoveReportsEveryFinger() {
        assertThat(AndroidPointers.reportsFor(finger(MotionEvent.ACTION_MOVE, 1_000, at(20, 40), at(100, 200)),
                TWO_PIXELS_A_DP)).extracting(PointerReport::change, PointerReport::pointer)
                .containsExactly(
                        tuple(PointerChange.MOVE, 0),
                        tuple(PointerChange.MOVE, 1));
    }

    @Test
    @DisplayName("a cancel cancels every finger")
    void aCancelCancelsEveryFinger() {
        assertThat(AndroidPointers.reportsFor(finger(MotionEvent.ACTION_CANCEL, 1_000, at(20, 40), at(100, 200)),
                TWO_PIXELS_A_DP)).extracting(PointerReport::change).containsExactly(PointerChange.CANCEL, PointerChange.CANCEL);
    }

    @Test
    @DisplayName("a mouse's secondary button is the secondary press, not by touch")
    void aMousesSecondaryButton() {
        MotionEvent pressed = motion(MotionEvent.ACTION_DOWN, 1_000, MotionEvent.TOOL_TYPE_MOUSE, 0,
                MotionEvent.BUTTON_SECONDARY, at(20, 40));

        assertThat(AndroidPointers.reportsFor(pressed, TWO_PIXELS_A_DP)).extracting(PointerReport::button, PointerReport::byTouch)
                .containsExactly(tuple(PointerButton.SECONDARY, false));
    }

    @Test
    @DisplayName("a mouse's tertiary button is the middle press")
    void aMousesTertiaryButton() {
        MotionEvent pressed = motion(MotionEvent.ACTION_DOWN, 1_000, MotionEvent.TOOL_TYPE_MOUSE, 0,
                MotionEvent.BUTTON_TERTIARY, at(20, 40));

        assertThat(AndroidPointers.reportsFor(pressed, TWO_PIXELS_A_DP)).extracting(PointerReport::button)
                .containsExactly(PointerButton.MIDDLE);
    }

    @Test
    @DisplayName("control and shift held on a keyboard are said")
    void theKeysHeld() {
        MotionEvent pressed = motion(MotionEvent.ACTION_DOWN, 1_000, MotionEvent.TOOL_TYPE_FINGER,
                KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON, 0, at(20, 40));

        assertThat(AndroidPointers.reportsFor(pressed, TWO_PIXELS_A_DP)).extracting(PointerReport::control, PointerReport::shift)
                .containsExactly(tuple(true, true));
    }

    @Test
    @DisplayName("taken from the device's ViewConfiguration, a quick second tap in place says double")
    void fromTheDevicesConfiguration() {
        PointerPresses presses = new PointerPresses(
                AndroidPointers.pressRule(InstrumentationRegistry.getInstrumentation().getTargetContext()));
        presses.take(new PointerReport(PointerChange.DOWN, 0, 1_000, 50, 50, PointerButton.MAIN, true, false, false), 1_000);
        presses.take(new PointerReport(PointerChange.UP, 0, 1_050, 50, 50, PointerButton.MAIN, true, false, false), 1_050);

        assertThat(presses.take(new PointerReport(PointerChange.DOWN, 0, 1_150, 51, 51,
                PointerButton.MAIN, true, false, false), 1_150))
                .containsExactly(new ScreenReport(ScreenEventType.DOWN,
                        new ScreenEventDetail.Pointer(51, 51, Set.of(PointerFlag.DOUBLE, PointerFlag.TOUCH))));
    }

    @Test
    @DisplayName("taken from the device's ViewConfiguration, a finger held past its long press time is alt-down")
    void aLongPressFromTheDevicesConfiguration() {
        long longPress = ViewConfiguration.getLongPressTimeout();
        PointerPresses presses = new PointerPresses(
                AndroidPointers.pressRule(InstrumentationRegistry.getInstrumentation().getTargetContext()));
        presses.take(new PointerReport(PointerChange.DOWN, 0, 1_000, 50, 50, PointerButton.MAIN, true, false, false), 1_000);

        assertThat(presses.passTime(1_000 + longPress - 1)).isEmpty();
        assertThat(presses.passTime(1_000 + longPress))
                .containsExactly(new ScreenReport(ScreenEventType.ALT_DOWN,
                        new ScreenEventDetail.Pointer(50, 50, Set.of(PointerFlag.TOUCH))));
    }
}
