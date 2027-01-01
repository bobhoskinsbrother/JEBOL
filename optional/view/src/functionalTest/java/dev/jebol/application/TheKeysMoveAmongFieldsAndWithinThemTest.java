package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheKeysMoveAmongFieldsAndWithinThemTest {

    private static final int TAB = 9;
    private static final int ENTER = 13;
    private static final HeldKeys SHIFT = new HeldKeys(false, true);
    private static final HeldKeys CONTROL = new HeldKeys(true, false);

    private static final class NobodyLooking implements OneSurfaceScreen.Viewer {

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
        }
    }

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(new NobodyLooking(), new WindowHistory(), new ClasspathFiles(), now::get);
    private Interpreter interpreter;

    private void start(GuiLook look) {
        interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withScreen(screen), OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));
        interpreter.declareApp(new DeclaredApp(OptionalInt.empty(), look));
        screen.measure(1280, 800);
        answerTo("""
                named: func [name /local found walk] [
                    walk: func [gob] [
                        foreach sub any [gob/pane []] [
                            if all [object? sub/data name = select sub/data 'name] [found: sub/data]
                            walk sub
                        ]
                    ]
                    walk w
                    found
                ]
                who: does [any [all [guie/focal-face any [select guie/focal-face 'name guie/focal-face/style]] 'nobody]]""");
    }

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private void deliver() {
        answerTo("loop 4 [wait [gui-event-port 0]]");
    }

    private void type(int codepoint) {
        type(codepoint, HeldKeys.NONE);
    }

    private void type(int codepoint, HeldKeys held) {
        screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(codepoint, held));
        deliver();
    }

    private void press(String name, HeldKeys held) {
        screen.report(ScreenEventType.CONTROL, new ScreenEventDetail.NamedKey(name, held));
        deliver();
    }

    @Nested
    @DisplayName("from one field to the next")
    class AmongFields {

        private void walkFrom(String first, int key, String... expected) {
            walkFrom(first, key, HeldKeys.NONE, expected);
        }

        private void walkFrom(String first, int key, HeldKeys held, String... expected) {
            answerTo("focus named '" + first);
            for (String each : expected) {
                type(key, held);
                assertThat(answerTo("who")).isEqualTo(each);
            }
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("Tab goes into a group, through it and out again, past what only shows, and round to the first")
        void goesThroughAGroup(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [
                        title "Tab"
                        one: field
                        two: password-field
                        group 2 [three: field go: button "x" four: field text "y"]
                        five: field
                    ]""");

            walkFrom("one", TAB, "two", "three", "go", "four", "five", "one");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("Shift and Tab go back the same way and round to the last, and Shift with Enter goes on")
        void goesBackThroughAGroup(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [
                        one: field
                        group 2 [two: field go: button "x" panel [three: field]]
                        text "y"
                        four: field
                    ]""");

            walkFrom("four", TAB, SHIFT, "three", "go", "two", "one", "four");
            walkFrom("one", ENTER, SHIFT, "two");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("Enter goes to the next field, past the buttons between, and after the last nobody has the keys")
        void entersTheNextField(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [one: field button "x" group [check "y" two: field] three: field button "z"]""");

            walkFrom("one", ENTER, "two", "three", "nobody");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("panels in groups, one that ends its panel and an empty one are all passed through")
        void goesThroughNestedPanels(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [
                        group [panel [tight [one: field] text "a"]]
                        panel [text "nothing here"]
                        group [text "b" panel [group [two: field]]]
                        three: field
                    ]""");

            walkFrom("one", TAB, "two", "three", "one");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("the text of a field that Tab or Enter goes to is selected, so what is typed replaces it")
        void selectsTheFieldsText(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [one: field "1" two: field "2" three: field notes: area "4"]
                    focus named 'one""");

            for (int key : new int[] {TAB, ENTER, TAB, 'd'}) {
                type(key);
                if (key != 'd') {
                    type('c');
                }
            }

            assertThat(answerTo("""
                    to tag! rejoin [get-face named 'one get-face named 'two get-face named 'three get-face named 'notes]"""))
                    .isEqualTo("<1cccd4>");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("an area is reached, and there Tab is typed")
        void reachesAnArea(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [one: field group [notes: area 200x80] two: field]
                    focus named 'one""");

            type(TAB);
            type('n');
            type(TAB);
            type('m');

            assertThat(answerTo("to tag! get-face named 'notes")).isEqualTo("<n\tm>");
            assertThat(answerTo("to tag! get-face named 'two")).isEqualTo("<>");
        }
    }

    @Nested
    @DisplayName("within a field")
    class WithinAField {

        private void showTwoWords(GuiLook look) {
            start(look);
            answerTo("""
                    w: view/no-wait [one: field "two words"]
                    one: named 'one
                    focus one
                    move-cursor one 'tail 1 none
                    marked: does [either one/state/mark-head [copy/part one/state/mark-head one/state/mark-tail] [{}]]""");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("Shift with an arrow marks text, and what is typed replaces it")
        void marksWithShift(GuiLook look) {
            showTwoWords(look);

            press("left", SHIFT);
            press("left", SHIFT);

            assertThat(answerTo("to tag! marked")).isEqualTo("<ds>");
            type('k');
            assertThat(answerTo("to tag! get-face one")).isEqualTo("<two work>");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("an arrow alone marks nothing, and takes a mark away")
        void unmarksWithAnArrow(GuiLook look) {
            showTwoWords(look);
            press("left", SHIFT);

            press("left", HeldKeys.NONE);

            assertThat(answerTo("to tag! marked")).isEqualTo("<>");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("Control with an arrow goes by a word")
        void goesByAWord(GuiLook look) {
            showTwoWords(look);

            press("left", CONTROL);
            type('s');

            assertThat(answerTo("to tag! get-face one")).isEqualTo("<two swords>");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("what is typed after a script sets or clears the text goes on from there")
        void goesOnAfterTextAScriptSets(GuiLook look) {
            showTwoWords(look);
            press("left", SHIFT);

            answerTo("set-face one {}");
            type('a');
            type('b');
            assertThat(answerTo("to tag! get-face one")).isEqualTo("<ab>");

            answerTo("set-face one {xyz}");
            type('!');
            assertThat(answerTo("to tag! get-face one")).isEqualTo("<xyz!>");

            press("left", SHIFT);
            answerTo("do-style one 'on-clear none");
            type('c');
            assertThat(answerTo("to tag! get-face one")).isEqualTo("<c>");

            answerTo("unfocus set-face one {new} focus one move-cursor one 'tail 1 none");
            type('d');
            assertThat(answerTo("to tag! get-face one")).isEqualTo("<newd>");
        }

        private void startsWithLongText(GuiLook look, String style) {
            start(look);
            answerTo("w: view/no-wait [one: @style options [min-size: 200x56 max-size: 200x56] two: field]"
                    .replace("@style", style) + """
                     one: named 'one
                    x-of: func [place /local text] [
                        text: one/gob/pane/1/text
                        one/gob/pane/1/offset/x + first caret-to-offset one/gob/pane/1 back tail text place
                    ]
                    cursor-x: does [x-of guie/typed/place-in-gob one one/state/cursor]
                    start-x: does [x-of last one/gob/pane/1/text]
                    end-x: does [x-of tail last one/gob/pane/1/text]
                    shows: func [x] [all [x >= 0 x < one/gob/size/x]]
                    focus one""");
            for (int letter : "Long text that goes well past the edge and ends HERE".codePoints().toArray()) {
                type(letter);
                assertThat(answerTo("true? shows cursor-x")).isEqualTo("#(true)");
            }
        }

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, field", "MATERIAL_DARK, field", "R3_2010, field", "MATERIAL, password-field"})
        @DisplayName("text longer than the field is scrolled so that the cursor stays in view")
        void followsTheCursor(GuiLook look, String style) {
            startsWithLongText(look, style);
            assertThat(answerTo("true? shows start-x")).isEqualTo("#(false)");

            press("home", HeldKeys.NONE);
            assertThat(answerTo("reduce [true? shows cursor-x true? shows end-x]")).isEqualTo("[#(true) #(false)]");
            press("end", HeldKeys.NONE);
            assertThat(answerTo("reduce [true? shows cursor-x true? shows start-x]")).isEqualTo("[#(true) #(false)]");
            for (int pressed = 0; pressed < 52; pressed++) {
                press("left", HeldKeys.NONE);
                assertThat(answerTo("true? shows cursor-x")).isEqualTo("#(true)");
            }
            assertThat(answerTo("true? shows start-x")).isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("a click in a field that is scrolled puts the cursor where it is clicked, and scrolls no further")
        void aClickLandsWhereItIsSeen(GuiLook look) {
            startsWithLongText(look, "field");
            answerTo("""
                    text: one/gob/pane/1
                    before: text/offset/x
                    place: skip tail last text/text -5
                    at-letter: caret-to-offset text back tail text/text place
                    do-style one 'on-click make event! compose [type: 'down offset: (at-letter + 1x4)]""");

            assertThat(answerTo("to tag! copy one/state/cursor")).isEqualTo("<HERE>".replace("HERE", " HERE"));
            assertThat(answerTo("equal? before text/offset/x")).isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("a field shows its beginning once it is left, and what a script sets")
        void showsItsBeginning(GuiLook look) {
            startsWithLongText(look, "field");

            answerTo("focus named 'two");
            assertThat(answerTo("true? shows start-x")).isEqualTo("#(true)");
            answerTo("focus one move-cursor one 'tail 1 none");
            type('!');
            assertThat(answerTo("true? shows start-x")).isEqualTo("#(false)");
            answerTo("set-face one {short}");
            assertThat(answerTo("reduce [true? shows start-x true? shows end-x]")).isEqualTo("[#(true) #(true)]");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("deleting from the end fills the field with what is before, and leaves no empty room")
        void leavesNoEmptyRoom(GuiLook look) {
            startsWithLongText(look, "field");

            for (int deleted = 0; deleted < 10; deleted++) {
                type(8);
                assertThat(answerTo("true? end-x > (one/gob/size/x / 2)")).isEqualTo("#(true)");
            }
        }

        @ParameterizedTest(name = "a {0}")
        @ValueSource(strings = {"area", "password-field"})
        @DisplayName("so it does in an area and in a field that hides its text")
        void goesOnInTheOthers(String style) {
            start(GuiLook.MATERIAL);
            answerTo("w: view/no-wait [one: " + style + " {old}] one: named 'one focus one");

            answerTo("set-face one {new}");
            type('a');

            assertThat(answerTo("to tag! get-face one")).isEqualTo("<newa>");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("Home, End and Delete do what they say")
        void goesToTheEnds(GuiLook look) {
            showTwoWords(look);

            press("home", HeldKeys.NONE);
            press("delete", HeldKeys.NONE);
            press("end", HeldKeys.NONE);
            type('!');

            assertThat(answerTo("to tag! get-face one")).isEqualTo("<wo words!>");
        }
    }
}
