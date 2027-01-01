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
import org.junit.jupiter.params.provider.EnumSource;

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
