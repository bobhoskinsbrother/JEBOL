package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.PasswordInput;
import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerFlag;
import dev.jebol.domain.host.PointerReport;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.PairValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class APasswordFieldHidesItsTextTest {

    private static final String TRUE = "#(true)";
    private static final int SELECT_ALL = 1;
    private static final int COPY = 3;
    private static final int BACKSPACE = 8;
    private static final int PASTE = 22;
    private static final int CUT = 24;

    private static final String HELPERS = """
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
            in-the-gob: func [face] [first back tail face/gob/pane/1/text]
            place-of: func [index /local shown] [
                shown: pass/gob/pane/1
                on-the-screen shown 1x8 + caret-to-offset shown back tail shown/text at in-the-gob pass index
            ]
            selected: does [
                either pass/state/mark-head [
                    copy/part pass/state/mark-head pass/state/mark-tail
                ] [""]
            ]
            go: func [where /marking] [
                move-cursor pass where 1 marking
                update-text-caret pass
            ]""";

    private static final class SomebodyLooking implements OneSurfaceScreen.Viewer {

        private final List<String> typingAskedFor = new ArrayList<>();
        private List<DrawingCommand> newest = List.of();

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
            newest = painting;
        }

        @Override
        public void takeTyping(String heading) {
            typingAskedFor.add("plain");
        }

        @Override
        public void takePassword(PasswordInput input) {
            typingAskedFor.add(input.holdsText() ? "password over text" : "password");
            places.add(input);
        }

        @Override
        public void movePassword(PasswordInput input) {
            places.add(input);
        }

        @Override
        public void releaseTyping() {
            typingAskedFor.add("released");
        }

        private final List<PasswordInput> places = new ArrayList<>();
    }

    private final SomebodyLooking viewer = new SomebodyLooking();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(viewer, new WindowHistory(), new ClasspathFiles(), now::get);
    private final RememberedClipboard clipboard = new RememberedClipboard("on the clipboard");
    private Interpreter interpreter;

    private void start(GuiLook look) {
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen).withClipboard(clipboard),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.WINDOWS)
                        .grant(HostService.CLIPBOARD)
                        .withTimeLimit(Duration.ofSeconds(50)));
        interpreter.declareApp(new DeclaredApp(OptionalInt.empty(), look));
        screen.measure(1280, 800);
        answerTo(HELPERS);
    }

    private void show(String password) {
        showIn(GuiLook.MATERIAL, password);
    }

    private void showIn(GuiLook look, String password) {
        start(look);
        answerTo(String.format("""
                w: view/no-wait [pass: password-field %s 300x56 other: field 300x56 box 300x150]
                pass: face-named w 'pass
                other: face-named w 'other""", password));
    }

    private void showFocused(String password) {
        show(password);
        answerTo("focus pass  pass/state/cursor: tail pass/state/cursor");
    }

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String tagged(String source) {
        return answerTo("to tag! " + source);
    }

    private void deliver() {
        answerTo("loop 4 [wait [gui-event-port 0]]");
    }

    private void type(int... codepoints) {
        for (int codepoint : codepoints) {
            screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(codepoint));
        }
        deliver();
    }

    private void press(String... named) {
        for (String key : named) {
            screen.report(ScreenEventType.CONTROL, new ScreenEventDetail.NamedKey(key));
        }
        deliver();
    }

    private void typeText(String text) {
        type(text.codePoints().toArray());
    }

    private int[] placeOf(String source) {
        interpreter.defineNewWordsIn(source);
        PairValue place = (PairValue) interpreter.run(source).value();
        return new int[] {(int) Math.round(place.x()), (int) Math.round(place.y())};
    }

    private String whatIsPainted() {
        answerTo("show-now");
        deliver();
        return viewer.newest.toString();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(GuiLook.class)
    @DisplayName("in every look its gob holds a dot for each character, and its value is the text")
    void dotsInEveryLook(GuiLook look) {
        showIn(look, "{open sesame}");

        assertThat(tagged("in-the-gob pass")).isEqualTo("<•••••••••••>");
        assertThat(tagged("get-face pass")).isEqualTo("<open sesame>");
        assertThat(answerTo("pass/gob/size = other/gob/size")).isEqualTo(TRUE);
    }

    @Test
    @DisplayName("nothing painted holds the text until it is shown")
    void nothingPaintedHoldsTheText() {
        show("{sesame}");
        assertThat(whatIsPainted()).contains("••••••").doesNotContain("sesame");

        answerTo("set-face/field pass false 'hidden");

        assertThat(whatIsPainted()).contains("sesame").doesNotContain("•");
    }

    @Nested
    @DisplayName("typing")
    class Typing {

        @Test
        @DisplayName("in an empty one gives a dot a character, one outside the 16-bit range included")
        void anEmptyOne() {
            showFocused("{}");
            assertThat(answerTo("empty? in-the-gob pass")).isEqualTo(TRUE);

            typeText("a é😀");

            assertThat(tagged("in-the-gob pass")).isEqualTo("<••••>");
            assertThat(tagged("get-face pass")).isEqualTo("<a é😀>");
        }

        @Test
        @DisplayName("goes in at the cursor, and backspace and delete take the character beside it")
        void editsAtTheCursor() {
            showFocused("{abcd}");
            press("left", "left");

            typeText("X");
            type(BACKSPACE, BACKSPACE);
            press("delete");
            typeText("Y");

            assertThat(tagged("get-face pass")).isEqualTo("<aYd>");
            assertThat(answerTo("(length? get-face pass) = length? in-the-gob pass")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("is drawn with the caret where the cursor is")
        void theCaretIsAtTheCursor() {
            showFocused("{abcd}");

            press("left");

            assertThat(answerTo("""
                    caret: select pass/gob/pane/1/text 'caret
                    reduce [index? caret/caret/2  same? head caret/caret/2 in-the-gob pass  index? pass/state/cursor]"""))
                    .isEqualTo("[4 #(true) 4]");
        }

        @Test
        @DisplayName("over a selection replaces it")
        void replacesTheSelection() {
            showFocused("{abcd}");

            type(SELECT_ALL);
            typeText("xy");

            assertThat(tagged("get-face pass")).isEqualTo("<xy>");
            assertThat(tagged("in-the-gob pass")).isEqualTo("<••>");
        }

        @Test
        @DisplayName("a paste goes in whole")
        void pastes() {
            showFocused("{a}");

            type(PASTE);

            assertThat(tagged("get-face pass")).isEqualTo("<aon the clipboard>");
            assertThat(answerTo("length? in-the-gob pass")).isEqualTo("17");
        }
    }

    @Nested
    @DisplayName("showing and hiding")
    class ShowingAndHiding {

        @Test
        @DisplayName("keeps the text, the cursor, the selection and the focus")
        void keepsEverythingElse() {
            showFocused("{open sesame}");
            answerTo("go 'left  go/marking 'left  go/marking 'left");
            String before = answerTo(state());

            answerTo("set-face/field pass false 'hidden");
            assertThat(tagged("in-the-gob pass")).isEqualTo("<open sesame>");
            assertThat(answerTo(state())).isEqualTo(before);

            answerTo("set-face/field pass true 'hidden");
            assertThat(tagged("in-the-gob pass")).isEqualTo("<•••••••••••>");
            assertThat(answerTo(state())).isEqualTo(before);
        }

        private String state() {
            return """
                    caret: select pass/gob/pane/1/text 'caret
                    reduce [
                        get-face pass index? pass/state/cursor selected same? pass guie/focal-face
                        index? caret/caret/2 index? caret/start/2 index? caret/end/2
                    ]""";
        }

        @Test
        @DisplayName("typing goes on where it was after either")
        void typingGoesOn() {
            showFocused("{ab}");

            answerTo("set-face/field pass false 'hidden");
            typeText("c");
            assertThat(tagged("in-the-gob pass")).isEqualTo("<abc>");

            answerTo("set-face/field pass true 'hidden");
            typeText("d");
            assertThat(tagged("in-the-gob pass")).isEqualTo("<••••>");
            assertThat(tagged("get-face pass")).isEqualTo("<abcd>");
        }

        @Test
        @DisplayName("one without the focus leaves the focus where it is")
        void doesNotTakeTheFocus() {
            show("{ab}");
            answerTo("focus other");

            answerTo("set-face/field pass false 'hidden");

            assertThat(answerTo("same? other guie/focal-face")).isEqualTo(TRUE);
            assertThat(tagged("in-the-gob pass")).isEqualTo("<ab>");
        }

        @ParameterizedTest(name = "a {0}")
        @ValueSource(strings = {"check", "switch"})
        @DisplayName("follows a control beside it, as the guide's example has it")
        void followsAControl(String control) {
            start(GuiLook.MATERIAL);
            answerTo(String.format("""
                    w: view/no-wait [
                        label "Password:"  pass: password-field {ab}
                        show-it: %s "Show it" do [set-face/field pass not value 'hidden]
                    ]
                    pass: face-named w 'pass
                    show-it: face-named w 'show-it""", control));
            int[] middle = placeOf("on-the-screen show-it/gob 24x24");

            for (String expected : new String[] {"<ab>", "<••>"}) {
                screen.report(ScreenEventType.DOWN, new ScreenEventDetail.At(middle[0], middle[1]));
                screen.report(ScreenEventType.UP, new ScreenEventDetail.At(middle[0], middle[1]));
                deliver();
                assertThat(tagged("in-the-gob pass")).isEqualTo(expected);
            }
        }

        @Test
        @DisplayName("one made with its hidden option off begins shown")
        void mayBeginShown() {
            start(GuiLook.MATERIAL);

            assertThat(tagged("""
                    (
                        w: view/no-wait [pass: password-field {ab} options [hidden: false]]
                        in-the-gob face-named w 'pass
                    )""")).isEqualTo("<ab>");
        }
    }

    @Nested
    @DisplayName("the value")
    class TheValue {

        @Test
        @DisplayName("set by the app is hidden")
        void setByTheApp() {
            show("{ab}");

            answerTo("set-face pass {another}");

            assertThat(tagged("in-the-gob pass")).isEqualTo("<•••••••>");
            assertThat(tagged("get-face pass")).isEqualTo("<another>");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"do-style pass 'on-clear none", "do-style pass 'on-reset none"})
        @DisplayName("cleared or reset leaves neither text nor dots")
        void clearedOrReset(String emptying) {
            show("{ab}");

            answerTo(emptying);

            assertThat(answerTo("reduce [empty? get-face pass empty? in-the-gob pass]"))
                    .isEqualTo("[#(true) #(true)]");
        }
    }

    @Nested
    @DisplayName("copying")
    class Copying {

        @ParameterizedTest(name = "key {0}")
        @ValueSource(ints = {COPY, CUT})
        @DisplayName("and cutting hidden text change neither the clipboard nor the text")
        void hiddenTextStays(int key) {
            showFocused("{sesame}");

            type(SELECT_ALL, key);

            assertThat(clipboard.held()).isEqualTo("on the clipboard");
            assertThat(tagged("get-face pass")).isEqualTo("<sesame>");
            assertThat(tagged("selected")).isEqualTo("<sesame>");
        }

        @Test
        @DisplayName("text that is shown works as in any field")
        void shownTextIsCopied() {
            showFocused("{sesame}");
            answerTo("set-face/field pass false 'hidden");

            type(SELECT_ALL, COPY);

            assertThat(clipboard.held()).isEqualTo("sesame");
        }
    }

    @Nested
    @DisplayName("words")
    class Words {

        @Test
        @DisplayName("the keys that go by a word go to the ends of hidden text")
        void wordKeysGoToTheEnds() {
            showFocused("{one two three}");

            answerTo("go 'back-word");
            assertThat(answerTo("index? pass/state/cursor")).isEqualTo("1");

            answerTo("go 'next-word");
            assertThat(answerTo("tail? pass/state/cursor")).isEqualTo(TRUE);
        }

        @Test
        @DisplayName("they stop at each word of shown text")
        void wordKeysStopAtShownWords() {
            showFocused("{one two three}");
            answerTo("set-face/field pass false 'hidden");

            answerTo("go 'back-word");

            assertThat(answerTo("index? pass/state/cursor")).isEqualTo("9");
        }

        @Test
        @DisplayName("a double click selects all of hidden text")
        void aDoubleClickSelectsAll() {
            show("{one two three}");
            int[] sixth = placeOf("place-of 6");

            screen.report(ScreenEventType.DOWN,
                    new ScreenEventDetail.Pointer(sixth[0], sixth[1], Set.of(PointerFlag.DOUBLE)));
            deliver();

            assertThat(tagged("selected")).isEqualTo("<one two three>");
        }
    }

    @Nested
    @DisplayName("a pointer")
    class APointer {

        private void point(ScreenEventType kind, int[] at) {
            screen.report(kind, new ScreenEventDetail.At(at[0], at[1]));
        }

        @Test
        @DisplayName("puts the cursor in the text at the dot pressed")
        void putsTheCursorAtTheDot() {
            show("{illicit wow}");
            int[] third = placeOf("place-of 3");

            point(ScreenEventType.DOWN, third);
            point(ScreenEventType.UP, third);
            deliver();

            assertThat(answerTo("reduce [index? pass/state/cursor  same? head pass/state/cursor get-face pass]"))
                    .isEqualTo("[3 #(true)]");
        }

        @Test
        @DisplayName("dragged selects the characters under the dots it passed")
        void dragSelects() {
            show("{illicit wow}");
            int[] from = placeOf("place-of 2");
            int[] to = placeOf("place-of 6");

            point(ScreenEventType.DOWN, from);
            for (int step = 1; step <= 6; step++) {
                point(ScreenEventType.MOVE, new int[] {from[0] + (to[0] - from[0]) * step / 6, from[1]});
            }
            point(ScreenEventType.UP, to);
            deliver();

            assertThat(tagged("selected")).isEqualTo("<llic>");
        }
    }

    @Nested
    @DisplayName("a long press")
    class ALongPress {

        private void finger(PointerChange change, int[] at) {
            screen.reportPointer(new PointerReport(change, 0, now.get(), at[0], at[1], PointerButton.MAIN,
                    true, false, false));
        }

        private void longPress(int[] at) {
            now.addAndGet(1_000);
            finger(PointerChange.DOWN, at);
            deliver();
            now.addAndGet(500);
            deliver();
            finger(PointerChange.UP, at);
            deliver();
        }

        private void tap(int[] at) {
            now.addAndGet(1_000);
            finger(PointerChange.DOWN, at);
            now.addAndGet(50);
            finger(PointerChange.UP, at);
            deliver();
        }

        @Test
        @DisplayName("on hidden text selects all of it, and offers paste and select all alone")
        void offersNoCopy() {
            show("{one two}");

            longPress(placeOf("place-of 6"));

            assertThat(tagged("selected")).isEqualTo("<one two>");
            assertThat(answerTo("touch-selection/items")).isEqualTo("[paste select-all]");
        }

        @Test
        @DisplayName("its paste takes the place of the text, hidden too")
        void pastes() {
            show("{one two}");
            longPress(placeOf("place-of 6"));

            tap(placeOf("touch-menu-place 'paste"));

            assertThat(tagged("get-face pass")).isEqualTo("<on the clipboard>");
            assertThat(answerTo("length? in-the-gob pass")).isEqualTo("16");
        }

        @Test
        @DisplayName("its handles move over the dots")
        void handlesMove() {
            show("{one two}");
            longPress(placeOf("place-of 6"));
            int[] handle = placeOf("touch-handle-place 'tail");
            int[] to = placeOf("place-of 4");

            now.addAndGet(1_000);
            finger(PointerChange.DOWN, handle);
            for (int step = 1; step <= 6; step++) {
                now.addAndGet(20);
                finger(PointerChange.MOVE, new int[] {
                        handle[0] + (to[0] - handle[0]) * step / 6, handle[1] + (to[1] - handle[1]) * step / 6});
                deliver();
            }
            finger(PointerChange.UP, to);
            deliver();

            assertThat(tagged("selected")).isEqualTo("<one>");
        }

        @Test
        @DisplayName("on shown text offers all four, on the word")
        void offersCopyWhenShown() {
            show("{one two}");
            answerTo("set-face/field pass false 'hidden");

            longPress(placeOf("place-of 6"));

            assertThat(tagged("selected")).isEqualTo("<two>");
            assertThat(answerTo("touch-selection/items")).isEqualTo("[cut copy paste select-all]");
        }
    }

    @Nested
    @DisplayName("the screen")
    class TheScreen {

        @Test
        @DisplayName("is asked for a password where the field is drawn, and told whether it holds text")
        void isAskedForAPassword() {
            show("{}");

            answerTo("focus pass");

            int[] corner = placeOf("on-the-screen pass/gob 0x0");
            int[] size = placeOf("pass/gob/size");
            assertThat(viewer.typingAskedFor).containsExactly("password");
            assertThat(Lists.last(viewer.places))
                    .isEqualTo(new PasswordInput(corner[0], corner[1], size[0], size[1], false));
        }

        @Test
        @DisplayName("is asked for plain typing once the text is shown, and for a password over text when it is hidden again")
        void followsShowingAndHiding() {
            showFocused("{ab}");
            viewer.typingAskedFor.clear();

            answerTo("set-face/field pass false 'hidden");
            answerTo("set-face/field pass true 'hidden");

            assertThat(viewer.typingAskedFor).containsExactly("plain", "password over text");
        }

        @Test
        @DisplayName("is asked for plain typing by a field that hides nothing, and by showing one without the focus for nothing")
        void plainFieldsStayPlain() {
            show("{ab}");

            answerTo("focus other  set-face/field pass false 'hidden");

            assertThat(viewer.typingAskedFor).containsExactly("plain");
        }

        @Test
        @DisplayName("is told the new place when the window moves")
        void followsTheWindow() {
            showFocused("{}");
            whatIsPainted();
            PasswordInput before = Lists.last(viewer.places);

            answerTo("w/offset: w/offset + 30x20  show w");
            whatIsPainted();

            PasswordInput after = Lists.last(viewer.places);
            assertThat(after.left() - before.left()).isEqualTo(30);
            assertThat(after.top() - before.top()).isEqualTo(20);
            assertThat(viewer.typingAskedFor).as("the keyboard is not asked for again").containsExactly("password");
        }

        @Test
        @DisplayName("is told its place once while nothing moves")
        void isToldOnce() {
            showFocused("{}");

            typeText("abc");
            whatIsPainted();

            assertThat(viewer.typingAskedFor).containsExactly("password");
            assertThat(viewer.places).hasSize(1);
        }

        @Test
        @DisplayName("hears no more of it once somebody presses elsewhere")
        void isReleased() {
            showFocused("{}");
            whatIsPainted();
            viewer.places.clear();
            int[] elsewhere = placeOf("w/offset + w/size - 20x20");

            screen.report(ScreenEventType.DOWN, new ScreenEventDetail.At(elsewhere[0], elsewhere[1]));
            deliver();
            answerTo("w/offset: w/offset + 30x20  show w");
            whatIsPainted();

            assertThat(viewer.typingAskedFor).containsExactly("password", "released");
            assertThat(viewer.places).isEmpty();
        }
    }
}
