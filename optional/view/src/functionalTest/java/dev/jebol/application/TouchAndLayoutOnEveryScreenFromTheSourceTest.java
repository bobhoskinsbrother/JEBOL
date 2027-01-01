package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerFlag;
import dev.jebol.domain.host.PointerReport;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.TouchTarget;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.PlacedText;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.render.Transform;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.PairValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TouchAndLayoutOnEveryScreenFromTheSourceTest {

    private static final String TRUE = "#(true)";
    private static final String FALSE = "#(false)";

    private static final String GUI_HELPERS = """
            face-named: func [window name /local found walk] [
                walk: func [gob] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data name = select sub/data 'name] [found: sub/data]
                        walk sub
                    ]
                ]
                walk window
                found
            ]
            on-the-screen: func [gob place /local reached] [
                reached: map-gob-offset/reverse gob place
                reached/1/offset + reached/2
            ]
            on-screen: func [window face] [
                on-the-screen face/gob face/gob/size / 2
            ]
            faces-within?: func [window wide /local fits walk] [
                fits: true
                walk: func [gob at] [
                    foreach sub any [gob/pane []] [
                        if all [
                            object? sub/data
                            sub = select sub/data 'gob
                            (at/x + sub/offset/x + sub/size/x) > (wide + 1)
                        ] [fits: false]
                        walk sub at + sub/offset
                    ]
                ]
                walk window 0x0
                fits
            ]
            clicked: false
            survey: [
                title "Opinion Survey"
                text "Do you want programs to be easy to build?"
                panel 2 [
                    label "Answer:"
                    group [radio "Agree" radio "Disagree" radio "Not sure"]
                    pad
                    check "I'm a programmer."
                    label "Name:"
                    name-field: field
                    label "Comment:"
                    comment-area: area
                ]
                group [
                    go: button "Submit" do [clicked: true]
                    button "Cancel" close
                ]
            ]""";

    private static final class SomebodyLooking implements OneSurfaceScreen.Viewer {

        private final List<List<DrawingCommand>> painted = new ArrayList<>();
        private int timesTypingTaken;
        private int timesTypingReleased;

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public TextMeasurement textMeasurement(DefaultFont carried) {
            return carried.measurement();
        }

        @Override
        public void paint(List<DrawingCommand> painting) {
            painted.add(painting);
        }

        @Override
        public void takeTyping(String heading) {
            timesTypingTaken++;
        }

        @Override
        public void releaseTyping() {
            timesTypingReleased++;
        }

        List<DrawingCommand> readTheLastPainted() {
            return Lists.last(painted);
        }

        private TouchTarget touchTarget = TouchTarget.REACH;

        @Override
        public TouchTarget touchTarget() {
            return touchTarget;
        }
    }

    private final SomebodyLooking viewer = new SomebodyLooking();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(viewer, new WindowHistory(), new ClasspathFiles(), now::get);
    private final RememberedClipboard clipboard = new RememberedClipboard("");

    private Interpreter onAScreenOf(int wide, int high) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen).withClipboard(clipboard),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.WINDOWS)
                        .grant(HostService.CLIPBOARD)
                        .grant(HostService.NAVIGATION)
                        .withTimeLimit(Duration.ofSeconds(50)));
        screen.measure(wide, high);
        answerTo(interpreter, GUI_HELPERS);
        return interpreter;
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static int[] readPlace(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        PairValue place = (PairValue) interpreter.run(source).value();
        return new int[] {(int) Math.round(place.x()), (int) Math.round(place.y())};
    }

    private static void deliver(Interpreter interpreter) {
        answerTo(interpreter, "loop 4 [wait [gui-event-port 0]]");
    }

    private void touch(ScreenEventType kind, int across, int down) {
        screen.report(kind, new ScreenEventDetail.Pointer(across, down, Set.of(PointerFlag.TOUCH)));
    }

    private static PointerReport raw(PointerChange change, int pointer, long at, int[] place,
                                     PointerButton button, boolean byTouch, boolean shift) {
        return new PointerReport(change, pointer, at, place[0], place[1], button, byTouch, false, shift);
    }

    private void fingerReports(PointerChange change, int pointer, long at, int[] place) {
        screen.reportPointer(raw(change, pointer, at, place, PointerButton.MAIN, true, false));
    }

    private void point(ScreenEventType kind, int across, int down) {
        screen.report(kind, new ScreenEventDetail.At(across, down));
    }

    private void tap(Interpreter interpreter, int[] at) {
        touch(ScreenEventType.DOWN, at[0], at[1]);
        touch(ScreenEventType.UP, at[0], at[1]);
        deliver(interpreter);
    }

    private void fingerDrags(Interpreter interpreter, int[] from, int[] to) {
        touch(ScreenEventType.DOWN, from[0], from[1]);
        for (int step = 1; step <= 6; step++) {
            touch(ScreenEventType.MOVE, from[0] + (to[0] - from[0]) * step / 6, from[1] + (to[1] - from[1]) * step / 6);
        }
        touch(ScreenEventType.UP, to[0], to[1]);
        deliver(interpreter);
    }

    private void mouseDrags(Interpreter interpreter, int[] from, int[] to) {
        point(ScreenEventType.DOWN, from[0], from[1]);
        for (int step = 1; step <= 6; step++) {
            point(ScreenEventType.MOVE, from[0] + (to[0] - from[0]) * step / 6, from[1] + (to[1] - from[1]) * step / 6);
        }
        point(ScreenEventType.UP, to[0], to[1]);
        deliver(interpreter);
    }

    private static int[] moved(int[] at, int across, int down) {
        return new int[] {at[0] + across, at[1] + down};
    }

    private static Interpreter watchingEveryPress(Interpreter interpreter) {
        answerTo(interpreter, """
                seen: copy []
                w: view/no-wait make gob! [size: 300x300 color: 10.20.30]
                handle-events [
                    name: 'watching
                    priority: 90
                    handler: func [event] [
                        if find [down up alt-down alt-up aux-down aux-up] event/type [
                            append/only seen reduce [to word! event/type event/offset event/flags]
                        ]
                        event
                    ]
                ]""");
        return interpreter;
    }

    private static Interpreter withAField(Interpreter interpreter, String text) {
        return withAField(interpreter, text, "");
    }

    private static Interpreter withAField(Interpreter interpreter, String text, String above) {
        answerTo(interpreter, String.format("""
                w: view/no-wait [%s words: field 300x24 %s box 300x150]
                words: face-named w 'words
                shown: sub-gob? words
                place-of: func [index] [
                    on-the-screen shown
                        1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit index
                ]
                selected: does [
                    all [words/state/mark-head copy/part words/state/mark-head words/state/mark-tail]
                ]""", above, text));
        return interpreter;
    }

    private static Interpreter withAField(Interpreter interpreter) {
        return withAField(interpreter, "{hello world}");
    }

    @Nested
    @DisplayName("the touch flag")
    class TheTouchFlag {

        private Interpreter watching(Interpreter interpreter) {
            answerTo(interpreter, """
                    seen: copy []
                    w: view/no-wait make gob! [size: 300x300 color: 10.20.30]
                    handle-events [
                        name: 'watching
                        priority: 90
                        handler: func [event] [
                            if find [down up move] event/type [
                                append/only seen reduce [to word! event/type event/offset event/flags]
                            ]
                            event
                        ]
                    ]""");
            return interpreter;
        }

        @Test
        @DisplayName("a finger's press reaches the script saying touch")
        void aFingersPressSaysTouch() {
            Interpreter interpreter = watching(onAScreenOf(1280, 800));
            int[] corner = readPlace(interpreter, "w/offset");

            touch(ScreenEventType.DOWN, corner[0] + 10, corner[1] + 20);

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[down 10x20 [touch]]]");
        }

        @Test
        @DisplayName("a mouse's press does not")
        void aMousesPressDoesNot() {
            Interpreter interpreter = watching(onAScreenOf(1280, 800));
            int[] corner = readPlace(interpreter, "w/offset");

            point(ScreenEventType.DOWN, corner[0] + 10, corner[1] + 20);

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[down 10x20 _]]");
        }

        @Test
        @DisplayName("a script cannot make an event say it, as R3's MAKE EVENT! sets no flag")
        void aScriptCannotMakeIt() {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, "error? try [make event! [type: 'down flags: [touch]]]"))
                    .isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("a press the screen counts as the second")
    class PressedTwice {

        private Interpreter withAField(Interpreter interpreter) {
            answerTo(interpreter, """
                    w: view/no-wait [words: field 300x24 "hello world"]
                    words: face-named w 'words
                    shown: sub-gob? words
                    world-at: on-the-screen shown
                        1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9
                    selected: does [
                        all [words/state/mark-head copy/part words/state/mark-head words/state/mark-tail]
                    ]""");
            return interpreter;
        }

        private void touchTwice(Interpreter interpreter, int[] at) {
            tap(interpreter, at);
            screen.report(ScreenEventType.DOWN,
                    new ScreenEventDetail.Pointer(at[0], at[1], Set.of(PointerFlag.DOUBLE, PointerFlag.TOUCH)));
            touch(ScreenEventType.UP, at[0], at[1]);
            deliver(interpreter);
        }

        private void clickTwice(Interpreter interpreter, int[] at) {
            point(ScreenEventType.DOWN, at[0], at[1]);
            point(ScreenEventType.UP, at[0], at[1]);
            screen.report(ScreenEventType.DOWN,
                    new ScreenEventDetail.Pointer(at[0], at[1], Set.of(PointerFlag.DOUBLE)));
            point(ScreenEventType.UP, at[0], at[1]);
            deliver(interpreter);
        }

        @Test
        @DisplayName("a finger's second tap on a field selects the word under it, as R3's double click does")
        void aDoubleTapSelectsTheWord() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));

            touchTwice(interpreter, readPlace(interpreter, "world-at"));

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<world>");
        }

        @Test
        @DisplayName("a mouse's second click on a field selects the word under it")
        void aDoubleClickSelectsTheWord() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));

            clickTwice(interpreter, readPlace(interpreter, "world-at"));

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<world>");
        }

        @Test
        @DisplayName("a single tap on a field places the caret and selects nothing")
        void aSingleTapSelectsNothing() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));

            tap(interpreter, readPlace(interpreter, "world-at"));

            assertThat(answerTo(interpreter, "reduce [selected index? words/state/cursor]")).isEqualTo("[_ 9]");
        }

        @Test
        @DisplayName("the second press reaches the script as a down saying double, and touch when a finger made it")
        void theSecondPressSaysDouble() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    seen: copy []
                    w: view/no-wait make gob! [size: 300x300 color: 10.20.30]
                    handle-events [
                        name: 'watching
                        priority: 90
                        handler: func [event] [
                            if event/type = 'down [append/only seen reduce [event/offset event/flags]]
                            event
                        ]
                    ]""");
            int[] corner = readPlace(interpreter, "w/offset");

            screen.report(ScreenEventType.DOWN, new ScreenEventDetail.Pointer(
                    corner[0] + 10, corner[1] + 20, Set.of(PointerFlag.DOUBLE, PointerFlag.TOUCH)));
            screen.report(ScreenEventType.DOWN, new ScreenEventDetail.Pointer(
                    corner[0] + 30, corner[1] + 40, Set.of(PointerFlag.DOUBLE)));

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[10x20 [double touch]] [30x40 [double]]]");
        }
    }

    @Nested
    @DisplayName("pointers a platform reports raw")
    class RawPointers {

        @Test
        @DisplayName("a finger's two quick taps on a field select the word under them")
        void twoQuickTapsSelectTheWord() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            int[] world = readPlace(interpreter, "place-of 9");

            fingerReports(PointerChange.DOWN, 0, 1_000, world);
            fingerReports(PointerChange.UP, 0, 1_050, world);
            fingerReports(PointerChange.DOWN, 0, 1_200, world);
            fingerReports(PointerChange.UP, 0, 1_250, world);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<world>");
        }

        @Test
        @DisplayName("two taps farther apart in time than the page's window select nothing")
        void twoSlowTapsSelectNothing() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            int[] world = readPlace(interpreter, "place-of 9");

            fingerReports(PointerChange.DOWN, 0, 1_000, world);
            fingerReports(PointerChange.UP, 0, 1_050, world);
            fingerReports(PointerChange.DOWN, 0, 1_551, world);
            fingerReports(PointerChange.UP, 0, 1_600, world);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "selected")).isEqualTo("_");
        }

        @Test
        @DisplayName("a shift press after a double tap moves the selection's end to it, as click-text-face does")
        void aShiftPressExtendsTheSelection() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            int[] world = readPlace(interpreter, "place-of 9");
            int[] hello = readPlace(interpreter, "place-of 3");

            fingerReports(PointerChange.DOWN, 0, 1_000, world);
            fingerReports(PointerChange.UP, 0, 1_050, world);
            fingerReports(PointerChange.DOWN, 0, 1_200, world);
            fingerReports(PointerChange.UP, 0, 1_250, world);
            screen.reportPointer(raw(PointerChange.DOWN, 0, 3_000, hello, PointerButton.MAIN, false, true));
            screen.reportPointer(raw(PointerChange.UP, 0, 3_050, hello, PointerButton.MAIN, false, true));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "index? words/state/mark-tail")).isEqualTo("3");
        }

        @Test
        @DisplayName("a right press reaches the script as alt-down and alt-up, saying shift when it was held")
        void aRightPressIsAlt() {
            Interpreter interpreter = watchingEveryPress(onAScreenOf(1280, 800));
            int[] corner = readPlace(interpreter, "w/offset");
            int[] place = moved(corner, 10, 20);

            screen.reportPointer(raw(PointerChange.DOWN, 0, 1_000, place, PointerButton.SECONDARY, false, true));
            screen.reportPointer(raw(PointerChange.UP, 0, 1_050, place, PointerButton.SECONDARY, false, false));

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[alt-down 10x20 [shift]] [alt-up 10x20 _]]");
        }

        @Test
        @DisplayName("a middle press reaches the script as aux-down and aux-up")
        void aMiddlePressIsAux() {
            Interpreter interpreter = watchingEveryPress(onAScreenOf(1280, 800));
            int[] place = moved(readPlace(interpreter, "w/offset"), 10, 20);

            screen.reportPointer(raw(PointerChange.DOWN, 0, 1_000, place, PointerButton.MIDDLE, false, false));
            screen.reportPointer(raw(PointerChange.UP, 0, 1_050, place, PointerButton.MIDDLE, false, false));

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[aux-down 10x20 _] [aux-up 10x20 _]]");
        }

        @Test
        @DisplayName("a second finger touching while the first is down is not heard")
        void aSecondFingerIsNotHeard() {
            Interpreter interpreter = watchingEveryPress(onAScreenOf(1280, 800));
            int[] corner = readPlace(interpreter, "w/offset");

            fingerReports(PointerChange.DOWN, 0, 1_000, moved(corner, 10, 20));
            fingerReports(PointerChange.DOWN, 1, 1_010, moved(corner, 100, 100));
            fingerReports(PointerChange.UP, 1, 1_020, moved(corner, 100, 100));
            fingerReports(PointerChange.UP, 0, 1_030, moved(corner, 10, 20));

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[down 10x20 [touch]] [up 10x20 [touch]]]");
        }
    }

    @Nested
    @DisplayName("a long press")
    class ALongPress {

        private void fingerAt(PointerChange change, int[] place) {
            fingerReports(change, 0, now.get(), place);
        }

        private void holdFinger(Interpreter interpreter, int[] place) {
            now.addAndGet(1_000);
            fingerAt(PointerChange.DOWN, place);
            deliver(interpreter);
            now.addAndGet(500);
            deliver(interpreter);
        }

        private void longPress(Interpreter interpreter, int[] place) {
            holdFinger(interpreter, place);
            fingerAt(PointerChange.UP, place);
            deliver(interpreter);
        }

        private void fingerTaps(Interpreter interpreter, int[] place) {
            now.addAndGet(1_000);
            fingerAt(PointerChange.DOWN, place);
            now.addAndGet(50);
            fingerAt(PointerChange.UP, place);
            deliver(interpreter);
        }

        private void dragFinger(Interpreter interpreter, int[] from, int[] to) {
            now.addAndGet(1_000);
            fingerAt(PointerChange.DOWN, from);
            for (int step = 1; step <= 6; step++) {
                now.addAndGet(20);
                fingerAt(PointerChange.MOVE, new int[] {
                        from[0] + (to[0] - from[0]) * step / 6, from[1] + (to[1] - from[1]) * step / 6});
                deliver(interpreter);
            }
            fingerAt(PointerChange.UP, to);
            deliver(interpreter);
        }

        private int[] menuPlace(Interpreter interpreter, String item) {
            return readPlace(interpreter, "touch-menu-place '" + item);
        }

        private int[] handlePlace(Interpreter interpreter, String end) {
            return readPlace(interpreter, "touch-handle-place '" + end);
        }

        @Test
        @DisplayName("a finger held still for the long-press time is down, then alt-down, then alt-up as it lifts")
        void isAltDownThenAltUp() {
            Interpreter interpreter = watchingEveryPress(onAScreenOf(1280, 800));
            int[] place = moved(readPlace(interpreter, "w/offset"), 10, 20);

            fingerAt(PointerChange.DOWN, place);
            now.addAndGet(500);
            fingerAt(PointerChange.UP, place);

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[down 10x20 [touch]] [alt-down 10x20 [touch]] [alt-up 10x20 [touch]]]");
        }

        @Test
        @DisplayName("a finger lifted a moment before the long-press time is a tap")
        void aShorterHoldIsATap() {
            Interpreter interpreter = watchingEveryPress(onAScreenOf(1280, 800));
            int[] place = moved(readPlace(interpreter, "w/offset"), 10, 20);

            fingerAt(PointerChange.DOWN, place);
            now.addAndGet(499);
            fingerAt(PointerChange.UP, place);

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[down 10x20 [touch]] [up 10x20 [touch]]]");
        }

        @Test
        @DisplayName("a mouse held down as long is a plain press, as a desktop has no long press")
        void aHeldMouseIsAPlainPress() {
            Interpreter interpreter = watchingEveryPress(onAScreenOf(1280, 800));
            int[] place = moved(readPlace(interpreter, "w/offset"), 10, 20);

            screen.reportPointer(raw(PointerChange.DOWN, 0, now.get(), place, PointerButton.MAIN, false, false));
            now.addAndGet(2_000);
            screen.reportPointer(raw(PointerChange.UP, 0, now.get(), place, PointerButton.MAIN, false, false));

            assertThat(answerTo(interpreter, "wait [system/ports/event 0]  seen"))
                    .isEqualTo("[[down 10x20 _] [up 10x20 _]]");
        }

        @Test
        @DisplayName("on a field's word, it selects the word")
        void selectsTheWord() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));

            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<world>");
        }

        @Test
        @DisplayName("on a field's word, it shows a menu of cut, copy, paste and select all")
        void showsTheMenu() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));

            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            assertThat(answerTo(interpreter, "touch-selection/items")).isEqualTo("[cut copy paste select-all]");
        }

        @Test
        @DisplayName("the menu sits above the selection where there is room, inside the window")
        void theMenuSitsAboveTheSelection() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800), "{hello world}", "box 300x150");

            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            assertThat(answerTo(interpreter, "(second touch-menu-place 'copy) < second place-of 9")).isEqualTo(TRUE);
            assertThat(answerTo(interpreter, "(first touch-menu-place 'cut) >= w/offset/x")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("the menu sits below the selection where there is no room above it")
        void theMenuSitsBelowTheSelectionAtTheTop() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));

            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            assertThat(answerTo(interpreter, "(second touch-menu-place 'copy) > second place-of 9")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("moving the finger before it lifts moves the selection's tail, as Android's does")
        void movingTheHeldFingerMovesTheTail() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            int[] hello = readPlace(interpreter, "place-of 3");

            holdFinger(interpreter, hello);
            int[] world = readPlace(interpreter, "place-of 10");
            for (int step = 1; step <= 6; step++) {
                now.addAndGet(20);
                fingerAt(PointerChange.MOVE, new int[] {
                        hello[0] + (world[0] - hello[0]) * step / 6, hello[1] + (world[1] - hello[1]) * step / 6});
                deliver(interpreter);
            }
            fingerAt(PointerChange.UP, world);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<hello wor>");
        }

        @Test
        @DisplayName("a finger that stays inside the word it pressed keeps the whole word, as a finger's tremble would lose it")
        void aFingerInsideTheWordKeepsIt() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            int[] world = readPlace(interpreter, "place-of 9");

            holdFinger(interpreter, world);
            for (int index : new int[] {8, 10, 9}) {
                now.addAndGet(20);
                fingerAt(PointerChange.MOVE, readPlace(interpreter, "place-of " + index));
                deliver(interpreter);
            }
            fingerAt(PointerChange.UP, world);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<world>");
        }

        @Test
        @DisplayName("moving the finger back past the word's start moves the head, and keeps the word")
        void movingBackMovesTheHead() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            int[] world = readPlace(interpreter, "place-of 9");
            int[] hello = readPlace(interpreter, "place-of 3");

            holdFinger(interpreter, world);
            now.addAndGet(20);
            fingerAt(PointerChange.MOVE, hello);
            deliver(interpreter);
            fingerAt(PointerChange.UP, hello);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<llo world>");
        }

        @Test
        @DisplayName("in an empty field, the menu offers only paste")
        void anEmptyFieldOffersPaste() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800), "{}");

            longPress(interpreter, readPlace(interpreter, "place-of 1"));

            assertThat(answerTo(interpreter, "touch-selection/items")).isEqualTo("[paste]");
        }

        @Test
        @DisplayName("copy puts the word on the clipboard, keeps the text and closes the menu")
        void copyCopies() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            fingerTaps(interpreter, menuPlace(interpreter, "copy"));

            assertThat(clipboard.held()).isEqualTo("world");
            assertThat(answerTo(interpreter, "words/facets/text-edit")).isEqualTo("\"hello world\"");
            assertThat(answerTo(interpreter, "touch-selection/face")).isEqualTo("_");
        }

        @Test
        @DisplayName("cut puts the word on the clipboard and takes it from the text")
        void cutCuts() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            fingerTaps(interpreter, menuPlace(interpreter, "cut"));

            assertThat(clipboard.held()).isEqualTo("world");
            assertThat(answerTo(interpreter, "to tag! words/facets/text-edit")).isEqualTo("<hello >");
        }

        @Test
        @DisplayName("paste puts the clipboard's text in place of the word")
        void pastePastes() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            clipboard.hold("there");
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            fingerTaps(interpreter, menuPlace(interpreter, "paste"));

            assertThat(answerTo(interpreter, "to tag! words/facets/text-edit")).isEqualTo("<hello there>");
        }

        @Test
        @DisplayName("paste in an empty field puts the clipboard's text in it")
        void pasteFillsAnEmptyField() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800), "{}");
            clipboard.hold("there");
            longPress(interpreter, readPlace(interpreter, "place-of 1"));

            fingerTaps(interpreter, menuPlace(interpreter, "paste"));

            assertThat(answerTo(interpreter, "to tag! words/facets/text-edit")).isEqualTo("<there>");
        }

        @Test
        @DisplayName("select all selects the whole text and keeps the menu")
        void selectAllSelectsEverything() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            fingerTaps(interpreter, menuPlace(interpreter, "select-all"));

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<hello world>");
            assertThat(answerTo(interpreter, "same? touch-selection/face words")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("dragging the handle at the selection's head moves the head")
        void theHeadHandleMovesTheHead() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            dragFinger(interpreter, handlePlace(interpreter, "head"),
                    moved(readPlace(interpreter, "place-of 1"), 0, 30));

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<hello world>");
        }

        @Test
        @DisplayName("dragging the handle at the selection's tail moves the tail")
        void theTailHandleMovesTheTail() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            dragFinger(interpreter, handlePlace(interpreter, "tail"),
                    moved(readPlace(interpreter, "place-of 10"), 0, 30));

            assertThat(answerTo(interpreter, "to tag! any [selected {}]")).isEqualTo("<wor>");
        }

        @Test
        @DisplayName("a handle sits below its end of the selection")
        void aHandleSitsBelowItsEnd() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            assertThat(answerTo(interpreter, "(second touch-handle-place 'head) > second place-of 7")).isEqualTo(TRUE);
            assertThat(answerTo(interpreter, "(first touch-handle-place 'head) < first touch-handle-place 'tail"))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a tap elsewhere in the field closes the menu, and places the cursor as a tap does")
        void aTapElsewhereClosesTheMenu() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            fingerTaps(interpreter, readPlace(interpreter, "place-of 3"));

            assertThat(answerTo(interpreter, "touch-selection/face")).isEqualTo("_");
            assertThat(answerTo(interpreter, "selected")).isEqualTo("_");
            assertThat(answerTo(interpreter, "index? words/state/cursor")).isEqualTo("3");
        }

        @Test
        @DisplayName("typing closes the menu")
        void typingClosesTheMenu() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed('x'));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "touch-selection/face")).isEqualTo("_");
            assertThat(answerTo(interpreter, "to tag! words/facets/text-edit")).isEqualTo("<hello x>");
        }

        @Test
        @DisplayName("the menu and the handles are drawn in the window, and gone once it closes")
        void theMarksAreDrawnAndRemoved() {
            Interpreter interpreter = withAField(onAScreenOf(1280, 800));
            String panes = "length? w/pane";
            String before = answerTo(interpreter, panes);
            longPress(interpreter, readPlace(interpreter, "place-of 9"));

            assertThat(answerTo(interpreter, panes)).isEqualTo(String.valueOf(Integer.parseInt(before) + 3));

            fingerTaps(interpreter, readPlace(interpreter, "place-of 3"));
            assertThat(answerTo(interpreter, panes)).isEqualTo(before);
        }

        @Test
        @DisplayName("on a button, it shows no menu")
        void aButtonShowsNoMenu() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait [go: button {Go}]  go: face-named w 'go");

            longPress(interpreter, readPlace(interpreter, "on-screen w go"));

            assertThat(answerTo(interpreter, "touch-selection/face")).isEqualTo("_");
        }
    }

    @Nested
    @DisplayName("size-class?")
    class SizeClasses {

        @ParameterizedTest(name = "a screen {0} wide is {1}")
        @CsvSource({"384, compact", "599, compact", "600, medium", "839, medium", "840, expanded", "1280, expanded"})
        @DisplayName("of the screen, given none")
        void ofTheScreen(int wide, String sizeClass) {
            Interpreter interpreter = onAScreenOf(wide, 800);

            assertThat(answerTo(interpreter, "size-class? none")).isEqualTo(sizeClass);
        }

        @Test
        @DisplayName("of a window, its own width")
        void ofAWindow() {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, """
                    reduce [
                        size-class? make gob! [size: 500x400]
                        size-class? make gob! [size: 700x400]
                        size-class? make gob! [size: 900x400]
                    ]""")).isEqualTo("[compact medium expanded]");
        }

        @Test
        @DisplayName("needs no GUI")
        void needsNoGui() {
            Interpreter interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withScreen(screen),
                    OutputPort.discard(),
                    Bounds.standard().grant(HostService.WINDOWS));
            screen.measure(384, 800);

            assertThat(answerTo(interpreter, "reduce [size-class? none value? 'guie]"))
                    .isEqualTo("[compact #(false)]");
        }
    }

    @Nested
    @DisplayName("a GUI window and its space")
    class TheLayout {

        @Test
        @DisplayName("opens at its natural size when that fits")
        void opensAtItsNaturalSizeWhenItFits() {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, """
                    w: view/no-wait survey
                    natural: w/size
                    unview w
                    w: view/no-wait survey
                    w/size = natural""")).isEqualTo(TRUE);
            assertThat(answerTo(interpreter, "w/size/x < 1280")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("opens as wide as a screen narrower than it, with every face reflowed inside")
        void isReflowedToANarrowerScreen() {
            Interpreter interpreter = onAScreenOf(300, 800);

            assertThat(answerTo(interpreter, "w: view/no-wait survey  w/size/x")).isEqualTo("300.0");
            deliver(interpreter);
            assertThat(answerTo(interpreter, "faces-within? w 300")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("on a phone 412 wide every radio and check is as wide as its mark and its whole label")
        void choicesKeepTheirLabelsOnAPhone() {
            Interpreter interpreter = onAScreenOf(412, 915);
            answerTo(interpreter, "w: view/no-wait survey");
            deliver(interpreter);

            assertThat(answerTo(interpreter, """
                    cut: copy []
                    walk: func [gob] [
                        foreach sub any [gob/pane []] [
                            if all [object? sub/data find [radio check] sub/data/style] [
                                needs: (first size-text-face sub/data 2000x100)
                                    + first select select face-font? sub/data 'para 'origin
                                if sub/size/x < needs [append cut reduce [select sub/data/facets 'text-body sub/size/x needs]]
                            ]
                            walk sub
                        ]
                    ]
                    walk w
                    empty? cut""")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a group that names no column count wraps the faces that do not fit onto the next row, as flex-wrap does")
        void aGroupWrapsOnAPhone() {
            Interpreter interpreter = onAScreenOf(300, 915);
            answerTo(interpreter, """
                    w: view/no-wait [group [a: radio {Agree} b: radio {Disagree} c: radio {Not sure}] field]""");
            deliver(interpreter);

            assertThat(answerTo(interpreter, """
                    a: face-named w 'a  b: face-named w 'b  c: face-named w 'c
                    reduce [a/gob/offset/y = b/gob/offset/y  c/gob/offset/y > a/gob/offset/y  c/gob/offset/x = a/gob/offset/x]"""))
                    .isEqualTo("[#(true) #(true) #(true)]");
        }

        @ParameterizedTest
        @CsvSource({"group 2", "panel 2", "group"})
        @DisplayName("has room for a row with a face whose min-size is wider and higher than its style's size")
        void hasRoomForALeastSize(String holder) {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, String.format("""
                    w: view/no-wait [%s [
                        words: text "a row" options [min-size: 380x90 max-size: 380x90]
                        go: button "Press"
                    ]]
                    words: face-named w 'words
                    go: face-named w 'go""", holder));

            assertThat(answerTo(interpreter, "words/gob/size")).isEqualTo("380x90");
            assertThat(answerTo(interpreter, "faces-within? w w/size/x")).isEqualTo(TRUE);
            assertThat(answerTo(interpreter, """
                    bottom: on-the-screen words/gob words/gob/size
                    bottom/y <= (w/offset/y + w/size/y)""")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("is as wide for a row with a min-size as for one with that size")
        void countsALeastSizeAsASize() {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, """
                    width-with: func [settings] [
                        w: view/no-wait compose/deep [group 2 [text "a row" options [(settings)] button "Press"]]
                        also w/size/x unview w
                    ]
                    (width-with [min-size: 380x24 max-size: 380x24]) = width-with [size: 380x24]""")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("has room for a panel whose own min-size is wider than the faces in it")
        void hasRoomForAPanelsLeastSize() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    w: view/no-wait [group 2 [
                        side: panel [text 40x24 "a"] options [min-size: 380x90 max-size: 380x90]
                        go: button "Press"
                    ]]
                    side: face-named w 'side""");

            assertThat(answerTo(interpreter, "side/gob/size")).isEqualTo("380x90");
            assertThat(answerTo(interpreter, "faces-within? w w/size/x")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("is no wider for a min-size that its style's size already is over")
        void aLeastSizeUnderTheSizeChangesNothing() {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, """
                    width-with: func [settings] [
                        w: view/no-wait compose/deep [group 2 [field options [(settings)] button "Press"]]
                        also w/size/x unview w
                    ]
                    (width-with [min-size: 10x10]) = width-with []""")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("takes a size said in the layout as it is said, over the face's min-size")
        void aSizeOfItsOwnIsTakenAsItIs() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    w: view/no-wait [group 2 [words: text "a row" 100x24 options [min-size: 380x24] button "Press"]]
                    words: face-named w 'words""");

            assertThat(answerTo(interpreter, "words/gob/size/x = 100")).isEqualTo(TRUE);
            assertThat(answerTo(interpreter, "w/size/x < 380")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a grid whose last row is short is as wide as all its columns, not only its last")
        void aShortLastRowCountsEveryColumn() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait [p: panel 2 [button {A} button {Wider than A} button {C}]]");

            assertThat(answerTo(interpreter, """
                    p: face-named w 'p
                    p/grid/tot-sizes/1/x = ((first p/grid/col-sizes/1) + (first p/grid/col-sizes/4))"""))
                    .isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a window that showed all it holds grows with the rows its groups wrapped onto, so none of it scrolls")
        void aWindowGrowsWithItsWrappedRows() {
            Interpreter interpreter = onAScreenOf(300, 915);
            answerTo(interpreter, """
                    w: view/no-wait [group [a: radio {Agree} b: radio {Disagree} c: radio {Not sure}] field]""");
            deliver(interpreter);

            assertThat(answerTo(interpreter, "w/size/y = w/1/size/y")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and the 2010 look wraps the same way")
        void the2010LookWrapsToo() {
            Interpreter interpreter = onAScreenOf(220, 915);
            answerTo(interpreter, """
                    w: view/no-wait [look r3-2010 group [a: radio {Agree} b: radio {Disagree} c: radio {Not sure}] field]""");
            deliver(interpreter);

            assertThat(answerTo(interpreter, """
                    a: face-named w 'a  c: face-named w 'c
                    c/gob/offset/y > a/gob/offset/y""")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("and keeps them in one row when there is room")
        void aGroupKeepsOneRowWhenItFits() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    w: view/no-wait [group [a: radio {Agree} b: radio {Disagree} c: radio {Not sure}] field]""");
            deliver(interpreter);

            assertThat(answerTo(interpreter, """
                    a: face-named w 'a  c: face-named w 'c
                    c/gob/offset/y = a/gob/offset/y""")).isEqualTo(TRUE);
        }

        @ParameterizedTest
        @ValueSource(strings = {"material", "r3-2010"})
        @DisplayName("panels that wrapped in a narrow window are side by side again, and as high as they were, once it is wide")
        void panelsComeBackBesideEachOther(String look) {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, String.format("""
                    w: view/no-wait [look %s group [
                        a: panel [button {One} group [button {Two} button {Three}]]
                        b: panel [button {Four} button {Five}]
                    ]]
                    natural: w/size
                    a: face-named w 'a  b: face-named w 'b
                    make-wide: func [size] [w/size: size  do-style w/data 'on-resize size]
                    is-beside: does [b/gob/offset/y = a/gob/offset/y]""", look));

            assertThat(answerTo(interpreter, """
                    make-wide as-pair natural/x * 0.6 700
                    narrow: is-beside
                    make-wide 1200x700
                    wide: is-beside
                    make-wide natural
                    reduce [narrow wide is-beside w/1/size/y = natural/y]"""))
                    .isEqualTo("[#(false) #(true) #(true) #(true)]");
        }

        @ParameterizedTest
        @ValueSource(strings = {"material", "r3-2010"})
        @DisplayName("a list made taller by a window is no taller by nature: a face hidden and shown again finds the room it had")
        void aListKeepsItsNaturalHeight(String look) {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, String.format("""
                    w: view/no-wait [look %s group 1 [text-list ["One" "Two"] button "Three"]]
                    natural: w/size/y
                    make-tall: func [size] [w/size: size  do-style w/data 'on-resize size]
                    make-tall as-pair w/size/x 700
                    recollect-sizes w/1/data
                    tall: natural-height? w/1/data
                    make-tall as-pair w/size/x natural
                    reduce [natural < 700  tall = natural  w/1/size/y = natural]""", look)))
                    .isEqualTo("[#(true) #(true) #(true)]");
        }

        @ParameterizedTest
        @ValueSource(strings = {"material", "r3-2010"})
        @DisplayName("a scroller laid out wide is moved by a drag across, and one laid out tall by a drag down")
        void aScrollerMovesAlongItsLongerSide(String look) {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, String.format("""
                    w: view/no-wait [look %s group 1 [
                        wide: scroller
                        rows: text-list ["One" "Two"]
                    ]]
                    wide: face-named w 'wide
                    tall: second select face-named w 'rows 'faces
                    drag: func [face moved] [
                        set-face face 0%%
                        do-style face 'on-drag make object! [base: 0%% delta: moved]
                        positive? get-face face
                    ]
                    reduce [drag wide 60x0  drag wide 0x60  drag tall 0x60  drag tall 60x0]""", look)))
                    .isEqualTo("[#(true) #(false) #(true) #(false)]");
        }

        @Test
        @DisplayName("but a group that names its column count keeps it on a phone")
        void aGroupWithAColumnCountKeepsIt() {
            Interpreter interpreter = onAScreenOf(412, 915);
            answerTo(interpreter, """
                    w: view/no-wait [group 3 [a: radio {Agree} b: radio {Disagree} c: radio {Not sure}] field]""");
            deliver(interpreter);

            assertThat(answerTo(interpreter, """
                    a: face-named w 'a  c: face-named w 'c
                    c/gob/offset/y = a/gob/offset/y""")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("but a plain gob window, which cannot take another size, keeps its own")
        void aFixedWindowKeepsItsSize() {
            Interpreter interpreter = onAScreenOf(300, 800);

            assertThat(answerTo(interpreter, "w: view/no-wait make gob! [size: 640x360]  w/size"))
                    .isEqualTo("640x360");
        }

        @Test
        @DisplayName("opens as tall as a screen shorter than it")
        void isAsTallAsAShorterScreen() {
            Interpreter interpreter = onAScreenOf(1280, 200);

            assertThat(answerTo(interpreter, "w: view/no-wait survey  w/size/y")).isEqualTo("200.0");
        }

        @Test
        @DisplayName("keeps an offset it was given wherever it still fits there")
        void keepsAGivenOffset() {
            Interpreter interpreter = onAScreenOf(1280, 800);

            assertThat(answerTo(interpreter, "w: view/no-wait/options survey [offset: 600x20]  w/offset"))
                    .isEqualTo("600x20");
        }

        @Test
        @DisplayName("reflows again when its space narrows, as a turn of the phone or a narrowed frame does")
        void reflowsWhenItsSpaceNarrows() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait survey");

            screen.measure(300, 800);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "w/size/x")).isEqualTo("300.0");
            assertThat(answerTo(interpreter, "faces-within? w 300")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("a finger in the GUI")
    class AFinger {

        @Test
        @DisplayName("tapping a button clicks it")
        void aTapClicks() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait survey");

            tap(interpreter, readPlace(interpreter, "on-screen w face-named w 'go"));

            assertThat(answerTo(interpreter, "clicked")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("moving less than the slop before lifting is still a tap")
        void aSmallMoveIsStillATap() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait survey");
            int[] at = readPlace(interpreter, "on-screen w face-named w 'go");

            touch(ScreenEventType.DOWN, at[0], at[1]);
            touch(ScreenEventType.MOVE, at[0] + 5, at[1] + 2);
            touch(ScreenEventType.UP, at[0] + 5, at[1] + 2);
            deliver(interpreter);

            assertThat(answerTo(interpreter, "clicked")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("dragging from a slider drags it, as a mouse does")
        void dragsASlider() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait [s: slider]  s: face-named w 's  was: get-face s");
            int[] at = readPlace(interpreter, "on-screen w s");

            fingerDrags(interpreter, at, moved(at, 60, 0));

            assertThat(answerTo(interpreter, "was <> get-face s")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("dragging on a window taller than its space scrolls what it holds, and clicks nothing")
        void scrollsATallWindow() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey  held: w/1/offset/y");
            int[] at = readPlace(interpreter, "w/offset + 200x150");

            fingerDrags(interpreter, at, moved(at, 0, -80));

            assertThat(answerTo(interpreter, "reduce [w/1/offset/y < held  clicked]"))
                    .isEqualTo("[#(true) #(false)]");
        }

        @Test
        @DisplayName("a mouse wheel's notch down over a window taller than its space scrolls what it holds up by 30")
        void aWheelScrollsATallWindow() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey  held: w/1/offset/y");
            int[] at = readPlace(interpreter, "w/offset + 4x150");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.SCROLL_LINE, new ScreenEventDetail.Scrolled(at[0], at[1], -30));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "held - w/1/offset/y")).isEqualTo("30.0");
        }

        @Test
        @DisplayName("a page of the wheel scrolls it by the window's height, and never past its end")
        void aPageOfTheWheelScrollsByTheWindow() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey  held: w/1/offset/y");
            int[] at = readPlace(interpreter, "w/offset + 4x150");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.SCROLL_PAGE, new ScreenEventDetail.Scrolled(at[0], at[1], -10));
            deliver(interpreter);
            assertThat(answerTo(interpreter, "held - w/1/offset/y")).isEqualTo("200.0");

            for (int page = 0; page < 10; page++) {
                screen.report(ScreenEventType.SCROLL_PAGE, new ScreenEventDetail.Scrolled(at[0], at[1], -10));
            }
            deliver(interpreter);
            assertThat(answerTo(interpreter, "w/1/offset/y = (w/size/y - w/1/size/y)")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("the wheel leaves a window that fits its space where it is")
        void aWheelLeavesAWindowThatFits() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait [button {A}]  held: w/1/offset");
            int[] at = readPlace(interpreter, "w/offset + 4x4");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.SCROLL_LINE, new ScreenEventDetail.Scrolled(at[0], at[1], -30));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "held = w/1/offset")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("the wheel over a text area scrolls the area, and not the window round it")
        void aWheelOverATextAreaScrollsTheArea() {
            Interpreter interpreter = onAScreenOf(1280, 300);
            answerTo(interpreter, """
                    w: view/no-wait [a: area 300x100 (form array/initial 40 {line^/}) b: area 300x400]
                    held: w/1/offset/y""");
            int[] at = readPlace(interpreter, "on-screen w face-named w 'a");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.SCROLL_LINE, new ScreenEventDetail.Scrolled(at[0], at[1], -30));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "held = w/1/offset/y")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a drag that began on a button and scrolled leaves the button unclicked")
        void aScrollFromAButtonDoesNotClickIt() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey");
            int[] bottom = readPlace(interpreter, "w/offset + 200x190");
            fingerDrags(interpreter, bottom, moved(bottom, 0, -180));
            int[] button = readPlace(interpreter, "on-screen w face-named w 'go");

            fingerDrags(interpreter, button, moved(button, 0, 60));

            assertThat(answerTo(interpreter, "clicked")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("dragging in a text area scrolls its text and selects nothing")
        void scrollsATextArea() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    w: view/no-wait [notes: area 200x60]
                    notes: face-named w 'notes
                    set-face notes form array/initial 40 "a line of text^/"
                    text-face: notes/gob/1/data
                    held: text-face/gob/1/offset/y""");
            int[] at = readPlace(interpreter, "on-screen w notes");

            fingerDrags(interpreter, at, moved(at, 0, -40));

            assertThat(answerTo(interpreter, "reduce [text-face/gob/1/offset/y < held  none? text-face/state/mark-head]"))
                    .isEqualTo("[#(true) #(true)]");
        }

        @Test
        @DisplayName("where a mouse dragging in a text area selects, as R3's does")
        void aMouseSelects() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    w: view/no-wait [notes: area 200x60]
                    notes: face-named w 'notes
                    set-face notes form array/initial 40 "a line of text^/"
                    text-face: notes/gob/1/data""");
            int[] at = readPlace(interpreter, "on-screen w notes");

            mouseDrags(interpreter, moved(at, -60, 0), moved(at, 40, 0));

            assertThat(answerTo(interpreter, "none? text-face/state/mark-head")).isEqualTo(FALSE);
        }
    }

    @Nested
    @DisplayName("zoom and rotate")
    class ZoomAndRotate {

        private static final String A_FACE_THAT_ZOOMS_AND_TURNS = """
                load-gui
                stylize [
                    zoomer: box [
                        actors: [
                            on-zoom: [set 'zoomed zoomed * arg/data  set 'zoomed-by arg/flags]
                            on-rotate: [set 'rotated rotated + arg/data]
                        ]
                    ]
                ]
                zoomed: 1.0  rotated: 0.0  zoomed-by: none
                w: view/no-wait [z: zoomer 300x300 box 300x100]""";

        private void fingersAt(PointerChange change, int[] centre, double apart, double degrees) {
            double across = Math.cos(Math.toRadians(degrees)) * apart / 2;
            double down = Math.sin(Math.toRadians(degrees)) * apart / 2;
            fingerReports(change, 0, now.get(), new int[] {
                    (int) Math.round(centre[0] - across), (int) Math.round(centre[1] - down)});
            fingerReports(change, 1, now.get(), new int[] {
                    (int) Math.round(centre[0] + across), (int) Math.round(centre[1] + down)});
        }

        private void pinch(Interpreter interpreter, int[] centre, double from, double to, double turned) {
            now.addAndGet(1_000);
            fingersAt(PointerChange.DOWN, centre, from, 0);
            for (int step = 1; step <= 6; step++) {
                now.addAndGet(16);
                fingersAt(PointerChange.MOVE, centre, from + (to - from) * step / 6, turned * step / 6);
                deliver(interpreter);
            }
            fingersAt(PointerChange.UP, centre, to, turned);
            deliver(interpreter);
        }

        private void tap(Interpreter interpreter, int[] place) {
            now.addAndGet(1_000);
            fingerReports(PointerChange.DOWN, 0, now.get(), place);
            now.addAndGet(50);
            fingerReports(PointerChange.UP, 0, now.get(), place);
            deliver(interpreter);
        }

        @Test
        @DisplayName("a pinch on a face that takes on-zoom gives it the factor, the touch flag with it")
        void aFaceTakesAPinch() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, A_FACE_THAT_ZOOMS_AND_TURNS);

            pinch(interpreter, readPlace(interpreter, "on-screen w face-named w 'z"), 100, 200, 0);

            assertThat(answerTo(interpreter, "reduce [round/to zoomed 0.01  zoomed-by]"))
                    .isEqualTo("[2.0 [touch]]");
        }

        @Test
        @DisplayName("two fingers turned on a face that takes on-rotate give it the angle, clockwise")
        void aFaceTakesATurn() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, A_FACE_THAT_ZOOMS_AND_TURNS);

            pinch(interpreter, readPlace(interpreter, "on-screen w face-named w 'z"), 160, 160, 90);

            assertThat(answerTo(interpreter, "reduce [round rotated  zoomed]")).isEqualTo("[90.0 1.0]");
        }

        @Test
        @DisplayName("a zoom with control held, as Ctrl and the wheel give one, goes to a face that takes on-zoom")
        void aFaceTakesAWheelsZoom() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, A_FACE_THAT_ZOOMS_AND_TURNS);
            int[] at = readPlace(interpreter, "on-screen w face-named w 'z");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.ZOOM,
                    new ScreenEventDetail.Gestured(at[0], at[1], 1.25, Set.of(PointerFlag.CONTROL)));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "reduce [zoomed  zoomed-by]")).isEqualTo("[1.25 [control]]");
        }

        @Test
        @DisplayName("a zoom with control held that no face takes is the page of the wheel R3 sends for Ctrl")
        void aWheelsZoomNoFaceTakesIsAPage() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey  held: w/1/offset/y");
            int[] at = readPlace(interpreter, "w/offset + 4x150");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.ZOOM,
                    new ScreenEventDetail.Gestured(at[0], at[1], 0.8, Set.of(PointerFlag.CONTROL)));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "held - w/1/offset/y")).isEqualTo("200.0");
        }

        @Test
        @DisplayName("a pinch on an image zooms its picture about the fingers, and drawn back to one it is whole again")
        void anImageZoomsItsPicture() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    load-gui
                    w: view/no-wait [pic: image 200x200]""");
            int[] middle = readPlace(interpreter, "on-screen w face-named w 'pic");

            pinch(interpreter, middle, 100, 200, 0);
            assertThat(answerTo(interpreter, """
                    pic: face-named w 'pic
                    reduce [round/to pic/facets/picture-zoom 0.01  round/to pic/facets/picture-origin 5]"""))
                    .isEqualTo("[2.0 -100x-100]");

            pinch(interpreter, middle, 200, 50, 0);
            assertThat(answerTo(interpreter, "reduce [pic/facets/picture-zoom  pic/facets/picture-origin]"))
                    .isEqualTo("[1.0 0x0]");
        }

        @Test
        @DisplayName("a pinch no face takes zooms the window, and a tap then lands on what it shows there")
        void aPinchNoFaceTakesZoomsTheWindow() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, """
                    clicked: false
                    w: view/no-wait [box 300x150 go: button "Go" do [clicked: true] box 300x150]""");
            int[] go = readPlace(interpreter, "on-screen w face-named w 'go");
            int[] centre = moved(go, 0, -40);
            int[] belowGo = moved(go, 0, 40);

            tap(interpreter, belowGo);
            assertThat(answerTo(interpreter, "clicked")).isEqualTo(FALSE);

            pinch(interpreter, centre, 100, 200, 0);
            tap(interpreter, belowGo);

            assertThat(answerTo(interpreter, "clicked")).isEqualTo(TRUE);
        }
    }

    @Nested
    @DisplayName("the gesture check example, as it is painted")
    class TheGestureCheckExample {

        private static final String GESTURE_CHECK = "/examples/gesture-check/gesture-check.reb";

        private Interpreter showingTheCheck() throws IOException {
            Interpreter interpreter = onAScreenOf(1280, 800);
            try (InputStream carried = TouchAndLayoutOnEveryScreenFromTheSourceTest.class
                    .getResourceAsStream(GESTURE_CHECK)) {
                answerTo(interpreter, new String(Objects.requireNonNull(carried, GESTURE_CHECK).readAllBytes(),
                        StandardCharsets.UTF_8));
            }
            deliver(interpreter);
            return interpreter;
        }

        private void twoFingers(Interpreter interpreter, int[] centre, double from, double to, double turned) {
            now.addAndGet(1_000);
            fingersAt(PointerChange.DOWN, centre, from, 0);
            for (int step = 1; step <= 6; step++) {
                now.addAndGet(16);
                fingersAt(PointerChange.MOVE, centre, from + (to - from) * step / 6, turned * step / 6);
                deliver(interpreter);
            }
            fingersAt(PointerChange.UP, centre, to, turned);
            deliver(interpreter);
        }

        private void fingersAt(PointerChange change, int[] centre, double apart, double degrees) {
            double across = Math.cos(Math.toRadians(degrees)) * apart / 2;
            double down = Math.sin(Math.toRadians(degrees)) * apart / 2;
            fingerReports(change, 0, now.get(), new int[] {
                    (int) Math.round(centre[0] - across), (int) Math.round(centre[1] - down)});
            fingerReports(change, 1, now.get(), new int[] {
                    (int) Math.round(centre[0] + across), (int) Math.round(centre[1] + down)});
        }

        private List<String> readPaintedLines() {
            return viewer.readTheLastPainted().stream()
                    .filter(DrawingCommand.Text.class::isInstance)
                    .map(DrawingCommand.Text.class::cast)
                    .flatMap(text -> text.text().lines().stream())
                    .map(line -> line.pieces().stream().map(PlacedText.PlacedPiece::text)
                            .collect(Collectors.joining())).collect(Lists.snapshot());
        }

        private Transform readPictureTransform() {
            return viewer.readTheLastPainted().stream()
                    .filter(DrawingCommand.Picture.class::isInstance)
                    .map(DrawingCommand.Picture.class::cast)
                    .filter(picture -> picture.image().size().equals(PairValue.of(300, 200)))
                    .findFirst()
                    .orElseThrow()
                    .transform();
        }

        @Test
        @DisplayName("each instruction is painted whole on a line of its own")
        void eachInstructionIsPaintedWhole() throws IOException {
            showingTheCheck();

            assertThat(readPaintedLines()).contains(
                    "1. Pinch and turn two fingers on the grey box: the line below says what it heard.",
                    "2. Pinch and turn two fingers on the checkered picture: it zooms and turns.",
                    "3. Swipe left with three fingers: back a page. Swipe right: forward.",
                    "4. Ctrl and the wheel over the grey box: a zoom with the control flag.");
        }

        @Test
        @DisplayName("a pinch on the grey box is painted on the line below the instructions")
        void aPinchIsPainted() throws IOException {
            Interpreter interpreter = showingTheCheck();

            twoFingers(interpreter, readPlace(interpreter, "on-screen checking face-named checking 'pad"), 100, 200, 0);

            assertThat(readPaintedLines()).anyMatch(line -> line.startsWith("zoom ")
                    && line.contains("total 2.0") && line.contains("[touch]"));
        }

        @Test
        @DisplayName("a turn on the grey box is painted on that line, clockwise")
        void aTurnIsPainted() throws IOException {
            Interpreter interpreter = showingTheCheck();

            twoFingers(interpreter, readPlace(interpreter, "on-screen checking face-named checking 'pad"), 160, 160, 90);

            assertThat(readPaintedLines()).anyMatch(line -> line.startsWith("rotate ")
                    && line.contains("total 90"));
        }

        @Test
        @DisplayName("Ctrl and the wheel over the grey box are painted as a zoom saying control")
        void controlAndTheWheelArePainted() throws IOException {
            Interpreter interpreter = showingTheCheck();
            int[] at = readPlace(interpreter, "on-screen checking face-named checking 'pad");

            point(ScreenEventType.MOVE, at[0], at[1]);
            screen.report(ScreenEventType.ZOOM,
                    new ScreenEventDetail.Gestured(at[0], at[1], 1.25, Set.of(PointerFlag.CONTROL)));
            deliver(interpreter);

            assertThat(readPaintedLines()).anyMatch(line -> line.startsWith("zoom 1.25")
                    && line.contains("[control]"));
        }

        @Test
        @DisplayName("an operator's Back is painted on the history line, as a swipe gives one")
        void backIsPainted() throws IOException {
            Interpreter interpreter = showingTheCheck();

            screen.navigation().reportMoveRequest(ScreenEventType.BACK);
            deliver(interpreter);

            assertThat(readPaintedLines()).contains("History: at [page 2]");
        }

        @Test
        @DisplayName("a pinch on the picture paints it twice as large")
        void aPinchZoomsThePicture() throws IOException {
            Interpreter interpreter = showingTheCheck();

            twoFingers(interpreter, readPlace(interpreter, "on-screen checking face-named checking 'picture"), 100, 200, 0);

            Transform drawn = readPictureTransform();
            assertThat(Math.hypot(drawn.acrossScale(), drawn.downSkew())).isCloseTo(2.0, within(0.05));
        }

        @Test
        @DisplayName("a turn on the picture paints it turned the same way")
        void aTurnTurnsThePicture() throws IOException {
            Interpreter interpreter = showingTheCheck();

            twoFingers(interpreter, readPlace(interpreter, "on-screen checking face-named checking 'picture"), 160, 160, 90);

            Transform drawn = readPictureTransform();
            assertThat(Math.toDegrees(Math.atan2(drawn.downSkew(), drawn.acrossScale()))).isCloseTo(90.0, within(2.0));
        }
    }

    @Nested
    @DisplayName("two fingers")
    class TwoFingers {

        private void bothTouch(int[] first, int[] second) {
            now.addAndGet(1_000);
            fingerReports(PointerChange.DOWN, 0, now.get(), first);
            fingerReports(PointerChange.DOWN, 1, now.get(), second);
        }

        private void bothMove(Interpreter interpreter, int[] first, int[] second, int down) {
            for (int step = 1; step <= 6; step++) {
                now.addAndGet(16);
                fingerReports(PointerChange.MOVE, 0, now.get(), moved(first, 0, down * step / 6));
                fingerReports(PointerChange.MOVE, 1, now.get(), moved(second, 0, down * step / 6));
                deliver(interpreter);
            }
        }

        private void bothLift(Interpreter interpreter, int[] first, int[] second) {
            fingerReports(PointerChange.UP, 1, now.get(), second);
            fingerReports(PointerChange.UP, 0, now.get(), first);
            deliver(interpreter);
        }

        @Test
        @DisplayName("moving up together over a window taller than its space scrolls what it holds up as far")
        void scrollATallWindow() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey  held: w/1/offset/y");
            int[] first = readPlace(interpreter, "w/offset + 200x150");
            int[] second = moved(first, 60, 0);

            bothTouch(first, second);
            bothMove(interpreter, first, second, -60);
            bothLift(interpreter, moved(first, 0, -60), moved(second, 0, -60));

            assertThat(answerTo(interpreter, "reduce [held - w/1/offset/y  clicked]")).isEqualTo("[60.0 #(false)]");
        }

        @Test
        @DisplayName("begun on a button, they scroll and leave the button unclicked")
        void leaveAButtonUnclicked() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, """
                    w: view/no-wait [go: button "Go" do [clicked: true] area 300x600]
                    held: w/1/offset/y""");
            int[] first = readPlace(interpreter, "on-screen w face-named w 'go");
            int[] second = moved(first, 0, 60);

            bothTouch(first, second);
            bothMove(interpreter, first, second, -40);
            bothLift(interpreter, moved(first, 0, -40), moved(second, 0, -40));

            assertThat(answerTo(interpreter, "reduce [held > w/1/offset/y  clicked]")).isEqualTo("[#(true) #(false)]");
        }

        @Test
        @DisplayName("over a text area, they scroll the area and not the window round it")
        void scrollATextArea() {
            Interpreter interpreter = onAScreenOf(1280, 300);
            answerTo(interpreter, """
                    w: view/no-wait [a: area 300x100 (form array/initial 40 {line^/}) b: area 300x400]
                    a: face-named w 'a
                    text-face: a/gob/1/data
                    held: w/1/offset/y
                    held-text: text-face/gob/1/offset/y""");
            int[] first = readPlace(interpreter, "on-screen w a");
            int[] second = moved(first, 40, 0);

            bothTouch(first, second);
            bothMove(interpreter, first, second, -60);
            bothLift(interpreter, moved(first, 0, -60), moved(second, 0, -60));

            assertThat(answerTo(interpreter, "reduce [held = w/1/offset/y  text-face/gob/1/offset/y < held-text]"))
                    .isEqualTo("[#(true) #(true)]");
        }

        @Test
        @DisplayName("begun on a field, which has no scroll bar, they scroll the window round it")
        void scrollTheWindowRoundAField() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, """
                    w: view/no-wait [entry: field "words" area 300x600]
                    held: w/1/offset/y""");
            int[] first = readPlace(interpreter, "on-screen w face-named w 'entry");
            int[] second = moved(first, 0, 60);

            bothTouch(first, second);
            bothMove(interpreter, first, second, -40);
            bothLift(interpreter, moved(first, 0, -40), moved(second, 0, -40));

            assertThat(answerTo(interpreter, "held - w/1/offset/y")).isEqualTo("40.0");
        }

        @Test
        @DisplayName("once one lifts, the other goes on scrolling from where it is, without a jump")
        void theFingerLeftGoesOnScrolling() {
            Interpreter interpreter = onAScreenOf(1280, 200);
            answerTo(interpreter, "w: view/no-wait survey");
            int[] first = readPlace(interpreter, "w/offset + 200x150");
            int[] second = moved(first, 60, 0);
            bothTouch(first, second);
            bothMove(interpreter, first, second, -40);
            fingerReports(PointerChange.UP, 1, now.get(), moved(second, 0, -40));
            deliver(interpreter);
            answerTo(interpreter, "held: w/1/offset/y");

            for (int step = 1; step <= 4; step++) {
                now.addAndGet(16);
                fingerReports(PointerChange.MOVE, 0, now.get(), moved(first, 0, -40 - 5 * step));
                deliver(interpreter);
            }

            assertThat(answerTo(interpreter, "held - w/1/offset/y")).isEqualTo("15.0");
        }
    }

    @Nested
    @DisplayName("the keyboard")
    class TheKeyboard {

        @Test
        @DisplayName("tapping a field takes the typing, so the keyboard rises")
        void tappingAFieldTakesTheTyping() {
            Interpreter interpreter = onAScreenOf(384, 800);
            answerTo(interpreter, "w: view/no-wait survey");
            deliver(interpreter);

            tap(interpreter, readPlace(interpreter, "on-screen w face-named w 'name-field"));

            assertThat(viewer.timesTypingTaken).isEqualTo(1);
        }

        @Test
        @DisplayName("tapping a button takes none")
        void tappingAButtonTakesNone() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "w: view/no-wait survey");

            tap(interpreter, readPlace(interpreter, "on-screen w face-named w 'go"));

            assertThat(viewer.timesTypingTaken).isZero();
        }

        @Test
        @DisplayName("tapping a field and then the window behind it lowers the keyboard")
        void tappingAwayLowersIt() {
            Interpreter interpreter = onAScreenOf(384, 800);
            answerTo(interpreter, "w: view/no-wait survey");
            deliver(interpreter);
            tap(interpreter, readPlace(interpreter, "on-screen w face-named w 'name-field"));

            tap(interpreter, readPlace(interpreter, "w/offset + 5x5"));

            assertThat(viewer.timesTypingReleased).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("the one-surface screen")
    class OneSurface {

        private Interpreter watching(Interpreter interpreter, String opening) {
            answerTo(interpreter, opening);
            answerTo(interpreter, """
                    seen: copy []
                    handle-events [
                        name: 'watching
                        priority: 90
                        handler: func [event] [
                            if find [down up move] event/type [
                                append/only seen reduce [to word! event/type event/offset event/flags]
                            ]
                            event
                        ]
                    ]""");
            return interpreter;
        }

        private String seen(Interpreter interpreter) {
            return answerTo(interpreter, "wait [system/ports/event 0]  seen");
        }

        private DrawingCommand.Fill findTheFillOf(int red, int green, int blue) {
            return viewer.readTheLastPainted().stream()
                    .filter(DrawingCommand.Fill.class::isInstance)
                    .map(DrawingCommand.Fill.class::cast)
                    .filter(fill -> fill.colour().red() == red && fill.colour().green() == green
                            && fill.colour().blue() == blue)
                    .findFirst()
                    .orElseThrow();
        }

        private static final String TOO_WIDE =
                "w: view/no-wait/options make gob! [size: 640x360 color: 200.10.30] [offset: 20x20]";

        private static final String WITH_A_FIELD_AT_THE_BOTTOM = """
                w: view/no-wait/options make gob! [size: 384x800 color: 10.20.30] [offset: 0x0]
                append w field: make gob! [offset: 0x700 size: 384x40 color: 200.10.30]
                show w
                show-soft-keyboard/attach field""";

        @Test
        @DisplayName("a gob window wider than the screen is shown smaller, keeping its proportions, at the top left")
        void aWindowTooWideIsShownSmaller() {
            watching(onAScreenOf(384, 800), TOO_WIDE);

            DrawingCommand.Fill backdrop = findTheFillOf(200, 10, 30);

            assertThat(backdrop.where().clip().across()).isZero();
            assertThat(backdrop.where().clip().down()).isZero();
            assertThat(backdrop.where().clip().wide()).isEqualTo(384);
            assertThat(backdrop.where().clip().high()).isEqualTo(216);
        }

        @Test
        @DisplayName("and still has its own size and offset")
        void keepsItsOwnSizeAndOffset() {
            Interpreter interpreter = watching(onAScreenOf(384, 800), TOO_WIDE);

            assertThat(answerTo(interpreter, "reduce [w/size w/offset]")).isEqualTo("[640x360 20x20]");
        }

        @Test
        @DisplayName("and a press where it was shown reaches it where it is")
        void aPressIsMappedBack() {
            Interpreter interpreter = watching(onAScreenOf(384, 800), TOO_WIDE);

            touch(ScreenEventType.DOWN, 192, 108);

            assertThat(seen(interpreter)).isEqualTo("[[down 320x180 [touch]]]");
        }

        @Test
        @DisplayName("a window that fits but lies partly beyond the screen is shown on it, and heard there")
        void aWindowPartlyOffIsShownOnIt() {
            Interpreter interpreter = watching(onAScreenOf(384, 800),
                    "w: view/no-wait/options make gob! [size: 100x100 color: 200.10.30] [offset: 350x10]");

            assertThat(findTheFillOf(200, 10, 30).where().clip().across()).isEqualTo(284);

            touch(ScreenEventType.DOWN, 300, 20);

            assertThat(seen(interpreter)).isEqualTo("[[down 16x10 [touch]]]");
        }

        @Test
        @DisplayName("show-soft-keyboard takes the typing")
        void showSoftKeyboardTakesTheTyping() {
            watching(onAScreenOf(384, 800), WITH_A_FIELD_AT_THE_BOTTOM);

            assertThat(viewer.timesTypingTaken).isEqualTo(1);
        }

        @Test
        @DisplayName("a keyboard covering the attached gob moves the picture up just enough, and a press is heard where it was")
        void theKeyboardMovesThePictureUp() {
            Interpreter interpreter = watching(onAScreenOf(384, 800), WITH_A_FIELD_AT_THE_BOTTOM);

            screen.measureKeyboard(300);
            seen(interpreter);

            assertThat(findTheFillOf(200, 10, 30).where().clip().down()).isEqualTo(700 - 240);

            touch(ScreenEventType.DOWN, 10, 480);

            assertThat(seen(interpreter)).isEqualTo("[[down 10x720 [touch]]]");
        }

        @Test
        @DisplayName("the keyboard going puts the picture back")
        void theKeyboardGoingPutsItBack() {
            Interpreter interpreter = watching(onAScreenOf(384, 800), WITH_A_FIELD_AT_THE_BOTTOM);
            screen.measureKeyboard(300);
            seen(interpreter);

            screen.measureKeyboard(0);
            seen(interpreter);

            assertThat(findTheFillOf(200, 10, 30).where().clip().down()).isEqualTo(700);
        }

        @Test
        @DisplayName("a touch outside the attached gob lowers the keyboard, and still reaches the script")
        void aTouchElsewhereLowersIt() {
            Interpreter interpreter = watching(onAScreenOf(384, 800), WITH_A_FIELD_AT_THE_BOTTOM);

            touch(ScreenEventType.DOWN, 10, 20);

            assertThat(seen(interpreter)).isEqualTo("[[down 10x20 [touch]]]");
            assertThat(viewer.timesTypingReleased).isEqualTo(1);
        }

        @Test
        @DisplayName("a touch on the attached gob keeps it")
        void aTouchOnItKeepsIt() {
            Interpreter interpreter = watching(onAScreenOf(384, 800), WITH_A_FIELD_AT_THE_BOTTOM);

            touch(ScreenEventType.DOWN, 10, 710);
            seen(interpreter);

            assertThat(viewer.timesTypingReleased).isZero();
        }
    }

    @Nested
    @DisplayName("touch targets")
    class TouchTargets {

        private static final String BESIDE = """
                below: func [face gap] [
                    on-the-screen face/gob as-pair face/gob/size/x / 2 face/gob/size/y - 1 + gap
                ]
                above: func [face gap] [
                    on-the-screen face/gob as-pair face/gob/size/x / 2 0 - gap
                ]
                hit: none
                """;

        private Interpreter showing(Interpreter interpreter, String layout) {
            answerTo(interpreter, BESIDE);
            answerTo(interpreter, "w: view/no-wait " + layout);
            deliver(interpreter);
            answerTo(interpreter, "foreach name [a b c p] [set name face-named w name]");
            return interpreter;
        }

        private Interpreter onAPhoneApp() {
            viewer.touchTarget = TouchTarget.LAYOUT;
            return onAScreenOf(412, 915);
        }

        private void click(Interpreter interpreter, int[] at) {
            point(ScreenEventType.DOWN, at[0], at[1]);
            point(ScreenEventType.UP, at[0], at[1]);
            deliver(interpreter);
        }

        @Test
        @DisplayName("the desktop and the web press by reach")
        void theDesktopAndTheWebReach() {
            assertThat(answerTo(onAScreenOf(1280, 800), "system/view/touch-target")).isEqualTo("reach");
        }

        @Test
        @DisplayName("a mobile app's screen lays out for touch")
        void aMobileAppLaysOut() {
            assertThat(answerTo(onAPhoneApp(), "system/view/touch-target")).isEqualTo("layout");
        }

        @Test
        @DisplayName("under reach a check stays 40 high, and a tap 3 below it checks it")
        void aTapBesideACheckChecksIt() {
            Interpreter interpreter = showing(onAScreenOf(800, 600), "[c: check {Remember me}]");

            tap(interpreter, readPlace(interpreter, "below c 3"));

            assertThat(answerTo(interpreter, "reduce [to integer! c/gob/size/y get-face c]")).isEqualTo("[40 #(true)]");
        }

        @Test
        @DisplayName("under reach a mouse's click beside it checks it too, as Material Web's target takes any pointer")
        void aClickBesideACheckChecksIt() {
            Interpreter interpreter = showing(onAScreenOf(800, 600), "[c: check {Remember me}]");

            click(interpreter, readPlace(interpreter, "below c 3"));

            assertThat(answerTo(interpreter, "get-face c")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("a tap beyond the reach checks nothing")
        void aTapBeyondTheReachChecksNothing() {
            Interpreter interpreter = showing(onAScreenOf(800, 600), "[c: check {Remember me}]");

            tap(interpreter, readPlace(interpreter, "below c 6"));

            assertThat(answerTo(interpreter, "true = get-face c")).isEqualTo(FALSE);
        }

        @Test
        @DisplayName("of two buttons, a tap in the gap between them goes to the nearer")
        void theNearerTakesIt() {
            Interpreter interpreter = showing(onAScreenOf(800, 600), """
                    [a: button {One} do [hit: 'one] b: button {Two} do [hit: 'two]]""");

            tap(interpreter, readPlace(interpreter, "below a 2"));
            String first = answerTo(interpreter, "hit");
            tap(interpreter, readPlace(interpreter, "above b 2"));

            assertThat(first + " " + answerTo(interpreter, "hit")).isEqualTo("one two");
        }

        @Test
        @DisplayName("the 2010 look's check takes a tap beside it too")
        void the2010LookReachesToo() {
            Interpreter interpreter = showing(onAScreenOf(800, 600), "[look r3-2010 c: check {Remember me}]");

            tap(interpreter, readPlace(interpreter, "below c 2"));

            assertThat(answerTo(interpreter, "get-face c")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("under layout a check takes 48 of height and is drawn 40 high in its middle")
        void aCheckTakesRoom() {
            Interpreter interpreter = showing(onAPhoneApp(), "[c: check {Remember me}]");

            assertThat(answerTo(interpreter, "reduce [to integer! c/gob/size/y to integer! c/facets/area-size/y]")).isEqualTo("[48 38]");
        }

        private double textBaseline() {
            return viewer.readTheLastPainted().stream()
                    .filter(DrawingCommand.Text.class::isInstance)
                    .map(DrawingCommand.Text.class::cast)
                    .flatMap(text -> text.text().lines().stream())
                    .flatMap(line -> line.pieces().stream())
                    .filter(piece -> piece.text().startsWith("hello"))
                    .findFirst().orElseThrow().baseline();
        }

        @ParameterizedTest(name = "a short {0} field keeps its text inside the outline while editing")
        @CsvSource({"material", "r3-2010"})
        void theTextMovesWithTheField(String look) {
            Interpreter interpreter = withAField(onAPhoneApp(), "{hello world}", "look " + look);
            deliver(interpreter);
            int middle = readPlace(interpreter, "on-screen w words")[1];
            double baseline = textBaseline();
            assertThat(baseline).isBetween((double) middle, middle + 12.0);

            tap(interpreter, readPlace(interpreter, "place-of 9"));
            screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed('x'));
            deliver(interpreter);

            assertThat(answerTo(interpreter, "to tag! words/facets/text-edit")).isEqualTo("<hello woxrld>");
            assertThat(textBaseline()).isCloseTo(baseline, within(0.5));
            assertThat(answerTo(interpreter, """
                    set-face words {new text}
                    reduce [shown/offset words/gob/size words/facets/area-size]"""))
                    .isEqualTo("[0x12 300x48 298x22]");
        }

        @Test
        @DisplayName("the same short field on a desktop keeps its text at the field's own origin")
        void theTextStaysPutUnderReach() {
            Interpreter interpreter = withAField(onAScreenOf(800, 600));
            assertThat(answerTo(interpreter, "shown/offset")).isEqualTo("0x0");
        }

        @Test
        @DisplayName("under layout a button's row is 48 high, and a tap 3 from its top edge presses it")
        void aButtonTakesRoom() {
            Interpreter interpreter = showing(onAPhoneApp(), "[b: button {Go} do [hit: 'go]]");

            tap(interpreter, readPlace(interpreter, "above b -2"));

            assertThat(answerTo(interpreter, "reduce [to integer! b/gob/size/y hit]")).isEqualTo("[48 go]");
        }

        @Test
        @DisplayName("under layout a press reaches a face 20 high at its place in what is drawn, 14 below the room's top")
        void aPressIsPlacedInTheDrawing() {
            Interpreter interpreter = onAPhoneApp();
            answerTo(interpreter, "load-gui");
            assertThat(answerTo(interpreter, """
                    stylize [
                        pressed-at: box [
                            facets: [size: 100x20 min-size: 100x20 max-size: 100x20]
                            actors: [on-click: [set 'hit arg/offset none]]
                        ]
                    ]
                    'styled""")).isEqualTo("styled");
            showing(interpreter, "[p: pressed-at]");
            assertThat(answerTo(interpreter, "object? p")).isEqualTo(TRUE);

            tap(interpreter, readPlace(interpreter, "above p -16"));

            assertThat(answerTo(interpreter, "reduce [to integer! p/gob/size/y to integer! hit/y]")).isEqualTo("[48 2]");
        }

        @Test
        @DisplayName("a script on the desktop that sets layout before VIEW gets the room")
        void aScriptChoosesLayout() {
            Interpreter interpreter = onAScreenOf(1280, 800);
            answerTo(interpreter, "system/view/touch-target: 'layout");
            showing(interpreter, "[c: check {Remember me}]");

            assertThat(answerTo(interpreter, "to integer! c/gob/size/y")).isEqualTo("48");
        }

        @Test
        @DisplayName("under layout the 2010 look's button takes room too")
        void the2010LookTakesRoom() {
            Interpreter interpreter = showing(onAPhoneApp(), "[look r3-2010 b: button {Go}]");

            assertThat(answerTo(interpreter, "b/gob/size/y >= 48")).isEqualTo(TRUE);
        }
    }
}
