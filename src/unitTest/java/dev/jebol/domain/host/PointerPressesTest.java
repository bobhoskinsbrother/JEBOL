package dev.jebol.domain.host;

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
    private static final long LONG_PRESS_MILLISECONDS = 400;

    private final PointerPresses pointerPresses = new PointerPresses(
            new PressRule(WINDOW_MILLISECONDS, TOUCH_SLOP, DOUBLE_PRESS_SLOP, LONG_PRESS_MILLISECONDS));

    private final ReportsReceivedWhenMade presses = new ReportsReceivedWhenMade();

    private final class ReportsReceivedWhenMade {

        List<ScreenReport> take(PointerReport report) {
            return pointerPresses.take(report, report.atMillis());
        }

        List<ScreenReport> passTime(long now) {
            return pointerPresses.passTime(now);
        }
    }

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
    @DisplayName("a long press")
    class ALongPress {

        @Test
        @DisplayName("a finger held in place for the long-press time is alt-down where it pressed, saying touch")
        void aHeldFingerIsAltDown() {
            presses.take(byTouch(press(1_000, 50, 50)));

            assertThat(presses.passTime(1_000 + LONG_PRESS_MILLISECONDS - 1)).isEmpty();
            assertThat(presses.passTime(1_000 + LONG_PRESS_MILLISECONDS))
                    .containsExactly(pointer(ScreenEventType.ALT_DOWN, 50, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("it is said once, however long the finger stays")
        void itIsSaidOnce() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.passTime(1_000 + LONG_PRESS_MILLISECONDS);

            assertThat(presses.passTime(5_000)).isEmpty();
        }

        @Test
        @DisplayName("its lift is alt-up, so a script sees R3's right click")
        void itsLiftIsAltUp() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.passTime(1_000 + LONG_PRESS_MILLISECONDS);

            assertThat(presses.take(byTouch(lift(1_600, 52, 51))))
                    .containsExactly(pointer(ScreenEventType.ALT_UP, 52, 51, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a cancel after it is alt-up too")
        void aCancelAfterItIsAltUp() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.passTime(1_000 + LONG_PRESS_MILLISECONDS);

            assertThat(presses.take(byTouch(report(PointerChange.CANCEL, 0, 1_600, 50, 50))))
                    .containsExactly(pointer(ScreenEventType.ALT_UP, 50, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("the finger's moves after it are still moves, so it can drag")
        void movesAfterItAreMoves() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.passTime(1_000 + LONG_PRESS_MILLISECONDS);

            assertThat(presses.take(byTouch(move(1_500, 120, 50))))
                    .containsExactly(pointer(ScreenEventType.MOVE, 120, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a finger that wandered past the touch slop first is no long press")
        void aWanderedFingerIsNot() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.take(byTouch(move(1_100, 50 + TOUCH_SLOP + 1, 50)));
            presses.take(byTouch(move(1_200, 50, 50)));

            assertThat(presses.passTime(1_000 + LONG_PRESS_MILLISECONDS)).isEmpty();
        }

        @Test
        @DisplayName("a finger that wandered only within the touch slop still long-presses")
        void aFingerWithinTheSlopStillIs() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.take(byTouch(move(1_100, 50 + TOUCH_SLOP, 50)));

            assertThat(presses.passTime(1_000 + LONG_PRESS_MILLISECONDS))
                    .containsExactly(pointer(ScreenEventType.ALT_DOWN, 50, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a finger lifted before the time is no long press")
        void aLiftedFingerIsNot() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.take(byTouch(lift(1_100, 50, 50)));

            assertThat(presses.passTime(1_000 + LONG_PRESS_MILLISECONDS)).isEmpty();
        }

        @Test
        @DisplayName("a mouse held down is no long press, as a desktop has none")
        void aHeldMouseIsNot() {
            presses.take(press(1_000, 50, 50));

            assertThat(presses.passTime(5_000)).isEmpty();
            assertThat(presses.take(lift(5_000, 50, 50)))
                    .containsExactly(pointer(ScreenEventType.UP, 50, 50));
        }

        @Test
        @DisplayName("a lift received after the time, with no time passed between, says the long press first")
        void aLateLiftSaysTheLongPressFirst() {
            presses.take(byTouch(press(1_000, 50, 50)));

            assertThat(presses.take(byTouch(lift(1_000 + LONG_PRESS_MILLISECONDS + 50, 50, 50))))
                    .containsExactly(
                            pointer(ScreenEventType.ALT_DOWN, 50, 50, PointerFlag.TOUCH),
                            pointer(ScreenEventType.ALT_UP, 50, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a long press is no tap, so a quick press after it is plain")
        void aLongPressIsNoTap() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.passTime(1_000 + LONG_PRESS_MILLISECONDS);
            presses.take(byTouch(lift(1_450, 50, 50)));

            assertThat(presses.take(byTouch(press(1_500, 50, 50))))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("the keys held at the press are said with it")
        void theKeysAtThePressAreSaid() {
            presses.take(holding(byTouch(press(1_000, 50, 50)), false, true));

            assertThat(presses.passTime(1_000 + LONG_PRESS_MILLISECONDS))
                    .containsExactly(pointer(ScreenEventType.ALT_DOWN, 50, 50, PointerFlag.SHIFT, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a second finger held down is no long press of its own")
        void aSecondFingerIsNot() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.take(byTouch(lift(1_050, 50, 50)));
            presses.take(byTouch(press(2_000, 50, 50)));
            presses.take(ofPointer(byTouch(press(2_010, 90, 90)), 1));
            presses.take(byTouch(lift(2_020, 50, 50)));

            assertThat(presses.passTime(3_000)).isEmpty();
        }
    }

    private static ScreenReport scrolled(int across, int down, int amount) {
        return new ScreenReport(ScreenEventType.SCROLL_LINE, new ScreenEventDetail.Scrolled(across, down, amount));
    }

    private static ScreenReport zoomed(int across, int down, double factor) {
        return new ScreenReport(ScreenEventType.ZOOM,
                new ScreenEventDetail.Gestured(across, down, factor, Set.of(PointerFlag.TOUCH)));
    }

    private static ScreenReport rotated(int across, int down, double degrees) {
        return new ScreenReport(ScreenEventType.ROTATE,
                new ScreenEventDetail.Gestured(across, down, degrees, Set.of(PointerFlag.TOUCH)));
    }

    @Nested
    @DisplayName("two fingers")
    class TwoFingers {

        private void twoFingersDown() {
            presses.take(byTouch(press(1_000, 50, 50)));
            presses.take(ofPointer(byTouch(press(1_010, 150, 50)), 1));
        }

        @Test
        @DisplayName("a second finger touching is not heard of itself")
        void theSecondFingersTouchIsNotHeard() {
            presses.take(byTouch(press(1_000, 50, 50)));

            assertThat(presses.take(ofPointer(byTouch(press(1_010, 150, 50)), 1))).isEmpty();
        }

        @Test
        @DisplayName("moving the two together scrolls a line of their movement down, at the point between them")
        void movingTogetherScrolls() {
            twoFingersDown();

            assertThat(presses.take(byTouch(move(1_020, 50, 60))))
                    .containsExactly(scrolled(100, 55, 5));
            assertThat(presses.take(ofPointer(byTouch(move(1_030, 150, 60)), 1)))
                    .containsExactly(scrolled(100, 60, 5));
        }

        @Test
        @DisplayName("moving them up scrolls the other way, as a wheel turned towards the operator does")
        void movingUpScrollsTheOtherWay() {
            twoFingersDown();

            assertThat(presses.take(byTouch(move(1_020, 50, 40))))
                    .containsExactly(scrolled(100, 45, -5));
        }

        @Test
        @DisplayName("a movement of less than a whole dp waits until it makes one")
        void aPartOfADpWaits() {
            twoFingersDown();

            assertThat(presses.take(byTouch(move(1_020, 50, 51)))).isEmpty();
            assertThat(presses.take(byTouch(move(1_030, 50, 52))))
                    .containsExactly(scrolled(100, 51, 1));
        }

        @Test
        @DisplayName("moving across alone scrolls nothing, as R3 reads only the vertical wheel")
        void movingAcrossScrollsNothing() {
            twoFingersDown();

            assertThat(presses.take(byTouch(move(1_020, 55, 50)))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(move(1_030, 155, 50)), 1))).isEmpty();
        }

        @Test
        @DisplayName("the first finger's moves are no moves while two are down")
        void theFirstFingersMovesAreNotMoves() {
            twoFingersDown();

            assertThat(presses.take(byTouch(move(1_020, 45, 50)))).isEmpty();
        }

        @Test
        @DisplayName("drawn apart past the slop, they zoom by how far apart they now are, at the point between them")
        void drawnApartTheyZoom() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(move(1_020, 250, 50)), 1)))
                    .containsExactly(zoomed(150, 50, 2.0));
        }

        @Test
        @DisplayName("drawn together, they zoom by less than one")
        void drawnTogetherTheyZoomOut() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(move(1_020, 100, 50)), 1)))
                    .containsExactly(zoomed(75, 50, 0.5));
        }

        @Test
        @DisplayName("drawn apart by less than the slop, they do not zoom")
        void withinTheSlopTheyDoNotZoom() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(move(1_020, 155, 50)), 1))).isEmpty();
        }

        @Test
        @DisplayName("once zooming, each move zooms by its own share, so the shares multiply to the whole")
        void eachMoveZoomsByItsShare() {
            twoFingersDown();
            presses.take(ofPointer(byTouch(move(1_020, 250, 50)), 1));

            assertThat(presses.take(byTouch(move(1_030, -50, 50))))
                    .containsExactly(zoomed(100, 50, 1.5));
            assertThat(presses.take(byTouch(move(1_040, -49, 50))))
                    .containsExactly(zoomed(100, 50, 299.0 / 300.0));
        }

        @Test
        @DisplayName("once zooming, moving both together is a zoom of one at the new point between them, and no scroll")
        void onceZoomingAMoveTogetherPans() {
            twoFingersDown();
            presses.take(ofPointer(byTouch(move(1_020, 250, 50)), 1));

            assertThat(presses.take(byTouch(move(1_030, 50, 90))))
                    .containsExactly(zoomed(150, 70, Math.hypot(200, 40) / 200));
            assertThat(presses.take(ofPointer(byTouch(move(1_040, 250, 90)), 1)))
                    .containsExactly(zoomed(150, 90, 200 / Math.hypot(200, 40)));
        }

        @Test
        @DisplayName("turned past fifteen degrees, they rotate by the angle turned, clockwise as the screen's down is")
        void turnedTheyRotate() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(move(1_020, 50, 150)), 1)))
                    .containsExactly(scrolled(50, 100, 50), rotated(50, 100, 90.0));
        }

        @Test
        @DisplayName("turned the other way, the angle is less than nothing")
        void turnedBackTheyRotateBack() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(move(1_020, 50, -50)), 1)))
                    .containsExactly(scrolled(50, 0, -50), rotated(50, 0, -90.0));
        }

        @Test
        @DisplayName("turned less than fifteen degrees, they do not rotate")
        void withinFifteenDegreesTheyDoNotRotate() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(move(1_020, 150, 70)), 1)))
                    .containsExactly(scrolled(100, 60, 10));
        }

        @Test
        @DisplayName("once rotating, each move rotates by the angle it turned")
        void eachMoveRotatesByItsShare() {
            twoFingersDown();
            presses.take(ofPointer(byTouch(move(1_020, 50, 150)), 1));

            assertThat(presses.take(ofPointer(byTouch(move(1_030, -50, 50)), 1)))
                    .containsExactly(scrolled(0, 50, -50), rotated(0, 50, 90.0));
        }

        @Test
        @DisplayName("the first finger's lift is still its up, so the press it began ends")
        void theFirstFingersLiftIsUp() {
            twoFingersDown();
            presses.take(byTouch(move(1_020, 50, 80)));

            assertThat(presses.take(byTouch(lift(1_030, 50, 80))))
                    .containsExactly(pointer(ScreenEventType.UP, 50, 80, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("once the second lifts, the first's moves are moves again")
        void afterTheSecondLiftsTheFirstMovesAgain() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(lift(1_020, 150, 50)), 1))).isEmpty();
            assertThat(presses.take(byTouch(move(1_030, 50, 90))))
                    .containsExactly(pointer(ScreenEventType.MOVE, 50, 90, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("once the first lifts, the second is heard no more")
        void afterTheFirstLiftsTheSecondIsNotHeard() {
            twoFingersDown();
            presses.take(byTouch(lift(1_020, 50, 50)));

            assertThat(presses.take(ofPointer(byTouch(move(1_030, 150, 90)), 1))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(lift(1_040, 150, 90)), 1))).isEmpty();
        }

        @Test
        @DisplayName("a third finger is not heard, and the two keep scrolling")
        void aThirdFingerIsNotHeard() {
            twoFingersDown();

            assertThat(presses.take(ofPointer(byTouch(press(1_020, 100, 100)), 2))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(move(1_030, 100, 200)), 2))).isEmpty();
            assertThat(presses.take(byTouch(move(1_040, 50, 70))))
                    .containsExactly(scrolled(100, 60, 10));
        }

        @Test
        @DisplayName("two fingers down are no long press")
        void twoFingersAreNoLongPress() {
            twoFingersDown();

            assertThat(presses.passTime(5_000)).isEmpty();
        }

        @Test
        @DisplayName("a press after two fingers is no double")
        void aPressAfterTwoFingersIsNoDouble() {
            twoFingersDown();
            presses.take(ofPointer(byTouch(lift(1_020, 150, 50)), 1));
            presses.take(byTouch(lift(1_030, 50, 50)));

            assertThat(presses.take(byTouch(press(1_100, 50, 50))))
                    .containsExactly(pointer(ScreenEventType.DOWN, 50, 50, PointerFlag.TOUCH));
        }

        @Test
        @DisplayName("a mouse held with a finger makes no two fingers")
        void aMouseAndAFingerAreNotTwo() {
            presses.take(press(1_000, 50, 50));
            presses.take(ofPointer(byTouch(press(1_010, 150, 50)), 1));

            assertThat(presses.take(move(1_020, 50, 80)))
                    .containsExactly(pointer(ScreenEventType.MOVE, 50, 80));
        }
    }

    @Nested
    @DisplayName("more than one pointer")
    class MoreThanOnePointer {

        @Test
        @DisplayName("a second pointer's touch and lift while the first is down are not heard as presses")
        void aSecondPointerIsIgnored() {
            presses.take(byTouch(press(1_000, 5, 6)));

            assertThat(presses.take(ofPointer(byTouch(press(1_010, 50, 60)), 1))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(move(1_020, 55, 60)), 1))).isEmpty();
            assertThat(presses.take(ofPointer(byTouch(lift(1_030, 55, 60)), 1))).isEmpty();
        }

        @Test
        @DisplayName("a second mouse pointer leaves the first heard")
        void theFirstIsStillHeardBesideAMouse() {
            presses.take(byTouch(press(1_000, 5, 6)));
            presses.take(ofPointer(press(1_010, 50, 60), 1));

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
