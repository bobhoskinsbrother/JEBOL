package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PointerPressesTest {

    private static final long WINDOW_MILLISECONDS = 300;
    private static final double TOUCH_SLOP = 20;
    private static final double DOUBLE_PRESS_SLOP = 100;

    private final PointerPresses presses =
            new PointerPresses(new DoublePressRule(WINDOW_MILLISECONDS, TOUCH_SLOP, DOUBLE_PRESS_SLOP));

    private static PointerReport report(PointerChange change, int pointer, long at, double across, double down) {
        return new PointerReport(change, pointer, at, across, down, PointerButton.MAIN, false, false, false);
    }

    private static PointerReport press(long at, double across, double down) {
        return report(PointerChange.DOWN, 0, at, across, down);
    }

    private static PointerReport lift(long at, double across, double down) {
        return report(PointerChange.UP, 0, at, across, down);
    }

    private static PointerReport move(long at, double across, double down) {
        return report(PointerChange.MOVE, 0, at, across, down);
    }

    private static PointerReport withButton(PointerReport report, PointerButton button) {
        return new PointerReport(report.change(), report.pointer(), report.atMillis(), report.across(),
                report.down(), button, report.byTouch(), report.control(), report.shift());
    }

    private static PointerReport byTouch(PointerReport report) {
        return new PointerReport(report.change(), report.pointer(), report.atMillis(), report.across(),
                report.down(), report.button(), true, report.control(), report.shift());
    }

    private static PointerReport holding(PointerReport report, boolean control, boolean shift) {
        return new PointerReport(report.change(), report.pointer(), report.atMillis(), report.across(),
                report.down(), report.button(), report.byTouch(), control, shift);
    }

    private static PointerReport ofPointer(PointerReport report, int pointer) {
        return new PointerReport(report.change(), pointer, report.atMillis(), report.across(),
                report.down(), report.button(), report.byTouch(), report.control(), report.shift());
    }

    private void tap(long at, double across, double down) {
        presses.take(press(at, across, down));
        presses.take(lift(at + 60, across, down));
    }

    private static ScreenReport pointer(ScreenEventType type, int across, int down, PointerFlag... flags) {
        Set<PointerFlag> raised = EnumSet.noneOf(PointerFlag.class);
        raised.addAll(List.of(flags));
        return new ScreenReport(type, new ScreenEventDetail.Pointer(across, down, raised));
    }

    @Nested
    @DisplayName("counting the second press")
    class CountingTheSecondPress {

        @Test
        @DisplayName("the first press is a plain down")
        void theFirstPressIsPlain() {
            assertThat(presses.take(press(1_000, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50));
        }

        @Test
        @DisplayName("a press soon after a tap, near where it was, says double")
        void aPressSoonAndNearSaysDouble() {
            tap(1_000, 50, 50);

            assertThat(presses.take(press(1_200, 80, 70)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 80, 70, PointerFlag.DOUBLE));
        }

        @Test
        @DisplayName("a press after the window has passed since the lift is plain")
        void aPressTooLateIsPlain() {
            tap(1_000, 50, 50);

            assertThat(presses.take(press(1_060 + WINDOW_MILLISECONDS + 1, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50));
        }

        @Test
        @DisplayName("a press exactly at the window still says double, as Android counts it")
        void aPressAtTheWindowSaysDouble() {
            tap(1_000, 50, 50);

            assertThat(presses.take(press(1_060 + WINDOW_MILLISECONDS, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50, PointerFlag.DOUBLE));
        }

        @Test
        @DisplayName("a press as far from the tap as the double-press slop is plain")
        void aPressTooFarIsPlain() {
            tap(1_000, 50, 50);

            assertThat(presses.take(press(1_200, 50 + DOUBLE_PRESS_SLOP, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 150, 50));
        }

        @Test
        @DisplayName("a press soon after a drag rather than a tap is plain")
        void aPressAfterADragIsPlain() {
            presses.take(press(1_000, 50, 50));
            presses.take(move(1_050, 50, 50 + TOUCH_SLOP + 1));
            presses.take(lift(1_100, 50, 50 + TOUCH_SLOP + 1));

            assertThat(presses.take(press(1_200, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50));
        }

        @Test
        @DisplayName("a pointer that wanders within the touch slop still taps")
        void aWanderWithinTheSlopStillTaps() {
            presses.take(press(1_000, 50, 50));
            presses.take(move(1_050, 50 + TOUCH_SLOP, 50));
            presses.take(lift(1_100, 50 + TOUCH_SLOP, 50));

            assertThat(presses.take(press(1_200, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50, PointerFlag.DOUBLE));
        }

        @Test
        @DisplayName("the press after a double starts again, plain")
        void theThirdPressIsPlain() {
            tap(1_000, 50, 50);
            tap(1_200, 50, 50);

            assertThat(presses.take(press(1_400, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50));
        }

        @Test
        @DisplayName("a press of another button between two presses keeps the second plain")
        void anotherButtonBetweenKeepsItPlain() {
            tap(1_000, 50, 50);
            presses.take(withButton(press(1_100, 50, 50), PointerButton.SECONDARY));
            presses.take(withButton(lift(1_150, 50, 50), PointerButton.SECONDARY));

            assertThat(presses.take(press(1_200, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50));
        }

        @Test
        @DisplayName("a cancelled press is no tap, so the press after it is plain")
        void aCancelledPressIsNoTap() {
            presses.take(press(1_000, 50, 50));
            presses.take(report(PointerChange.CANCEL, 0, 1_050, 50, 50));

            assertThat(presses.take(press(1_100, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50));
        }
    }

    @Nested
    @DisplayName("each button reports as R3's host reports it")
    class EachButton {

        @Test
        @DisplayName("the secondary button presses and lifts as alt-down and alt-up")
        void theSecondaryIsAlt() {
            assertThat(presses.take(withButton(press(1_000, 5, 6), PointerButton.SECONDARY)))
                    .containsExactly(pointer(ScreenEventType.ALT_DOWN, 5, 6));
            assertThat(presses.take(withButton(lift(1_050, 5, 6), PointerButton.SECONDARY)))
                    .containsExactly(pointer(ScreenEventType.ALT_UP, 5, 6));
        }

        @Test
        @DisplayName("the middle button presses and lifts as aux-down and aux-up")
        void theMiddleIsAux() {
            assertThat(presses.take(withButton(press(1_000, 5, 6), PointerButton.MIDDLE)))
                    .containsExactly(pointer(ScreenEventType.AUX_DOWN, 5, 6));
            assertThat(presses.take(withButton(lift(1_050, 5, 6), PointerButton.MIDDLE)))
                    .containsExactly(pointer(ScreenEventType.AUX_UP, 5, 6));
        }

        @Test
        @DisplayName("a second secondary press says double, as WM_RBUTTONDBLCLK does")
        void aSecondSecondaryPressSaysDouble() {
            presses.take(withButton(press(1_000, 5, 6), PointerButton.SECONDARY));
            presses.take(withButton(lift(1_050, 5, 6), PointerButton.SECONDARY));

            assertThat(presses.take(withButton(press(1_100, 5, 6), PointerButton.SECONDARY)))
                    .containsExactly(pointer(ScreenEventType.ALT_DOWN, 5, 6, PointerFlag.DOUBLE));
        }

        @Test
        @DisplayName("a lift reports the button that pressed, whatever the lift says")
        void aLiftReportsThePressingButton() {
            presses.take(withButton(press(1_000, 5, 6), PointerButton.SECONDARY));

            assertThat(presses.take(lift(1_050, 5, 6)))
                    .containsExactly(pointer(ScreenEventType.ALT_UP, 5, 6));
        }
    }

    @Nested
    @DisplayName("the flags")
    class TheFlags {

        @Test
        @DisplayName("a finger's press, move and lift each say touch")
        void aFingerSaysTouch() {
            assertThat(presses.take(byTouch(press(1_000, 5, 6))))
                    .containsExactly(pointer(ScreenEventType.DOWN, 5, 6, PointerFlag.TOUCH));
            assertThat(presses.take(byTouch(move(1_010, 7, 8))))
                    .containsExactly(pointer(ScreenEventType.MOVE, 7, 8, PointerFlag.TOUCH));
            assertThat(presses.take(byTouch(lift(1_020, 7, 8))))
                    .containsExactly(pointer(ScreenEventType.UP, 7, 8, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a pointer event says control and shift when they were held, as Check_Modifiers adds them")
        void theKeysHeldAreSaid() {
            assertThat(presses.take(holding(press(1_000, 5, 6), true, true)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 5, 6, PointerFlag.CONTROL, PointerFlag.SHIFT));
            assertThat(presses.take(holding(lift(1_050, 5, 6), false, true)))
                    .containsExactly(pointer(ScreenEventType.UP, 5, 6, PointerFlag.SHIFT));
        }

        @Test
        @DisplayName("a place is the whole dp it falls in")
        void aPlaceIsTheWholeDpItFallsIn() {
            assertThat(presses.take(press(1_000, 10.4, 20.9)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 10, 20));
        }
    }

    @Nested
    @DisplayName("more than one pointer")
    class MoreThanOnePointer {

        @Test
        @DisplayName("a second pointer touching while the first is down is ignored, and so are its moves and lift")
        void aSecondPointerIsIgnored() {
            presses.take(byTouch(press(1_000, 5, 6)));

            assertThat(presses.take(ofPointer(byTouch(press(1_010, 50, 60)), 1))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(move(1_020, 55, 65)), 1))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(lift(1_030, 55, 65)), 1))).isEmpty();
        }

        @Test
        @DisplayName("the first pointer is still heard while a second is down")
        void theFirstIsStillHeard() {
            presses.take(byTouch(press(1_000, 5, 6)));
            presses.take(ofPointer(byTouch(press(1_010, 50, 60)), 1));

            assertThat(presses.take(byTouch(move(1_020, 7, 8))))
                    .containsExactly(pointer(ScreenEventType.MOVE, 7, 8, PointerFlag.TOUCH));
            assertThat(presses.take(byTouch(lift(1_030, 7, 8))))
                    .containsExactly(pointer(ScreenEventType.UP, 7, 8, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("once the first lifts, another pointer's press is heard")
        void anotherIsHeardOnceTheFirstLifts() {
            presses.take(press(1_000, 5, 6));
            presses.take(lift(1_010, 5, 6));

            assertThat(presses.take(ofPointer(press(1_500, 50, 60), 7)))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 60));
        }

        @Test
        @DisplayName("a cancel of the pointer that is down lifts it")
        void aCancelLiftsThePointer() {
            presses.take(byTouch(press(1_000, 5, 6)));

            assertThat(presses.take(byTouch(report(PointerChange.CANCEL, 0, 1_050, 9, 9))))
                    .containsExactly(pointer(ScreenEventType.UP, 9, 9, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a mouse moving with nothing pressed is a move, as a hover is")
        void aHoverIsAMove() {
            assertThat(presses.take(move(1_000, 5, 6)))
                    .containsExactly(pointer(ScreenEventType.MOVE, 5, 6));
        }

        @Test
        @DisplayName("a lift with nothing pressed is ignored")
        void aStrayLiftIsIgnored() {
            assertThat(presses.take(lift(1_000, 5, 6))).isEmpty();
        }
    }
}
