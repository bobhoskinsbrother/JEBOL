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
import dev.jebol.domain.render.ClipRectangle;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.PlacedText;
import dev.jebol.domain.render.TextMeasurement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAreaShowsTheLineBeingTypedTest {

    private static final int ENTER = 13;

    private static final class Onlooker implements OneSurfaceScreen.Viewer {

        private volatile List<DrawingCommand> painted = List.of();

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
            painted = painting;
        }
    }

    private final Onlooker onlooker = new Onlooker();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(onlooker, new WindowHistory(), new ClasspathFiles(), now::get);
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
                box-of: func [face] [either select face 'faces [first face/faces] [face]]
                line-top: does [box/gob/pane/1/offset/y + second caret-xy? box/gob/pane/1]
                line-high: does [second face-char-size? box]
                sees-line: does [
                    true? all [line-top >= 0 box/gob/size/y >= (line-top + line-high)]
                ]
                sees-beginning: does [box/gob/pane/1/offset/y = 0]""");
    }

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        String answer = interpreter.display(interpreter.run(source));
        assertThat(answer).as(source).doesNotStartWith("** ");
        return answer;
    }

    private void deliver() {
        answerTo("loop 4 [wait [gui-event-port 0]]");
    }

    private void type(int codepoint) {
        screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(codepoint, HeldKeys.NONE));
        deliver();
    }

    private void press(String name) {
        screen.report(ScreenEventType.CONTROL, new ScreenEventDetail.NamedKey(name, HeldKeys.NONE));
        deliver();
    }

    private void startsWithAnArea(GuiLook look, String style) {
        start(look);
        answerTo("w: view/no-wait [one: @style 300x100 two: field]".replace("@style", style) + """
                 one: named 'one box: box-of one focus box""");
    }

    private void typesLines(int lines) {
        for (int line = 1; line <= lines; line++) {
            type('a');
            assertThat(answerTo("sees-line")).as("line " + line).isEqualTo("#(true)");
            type(ENTER);
            assertThat(answerTo("sees-line")).as("after line " + line).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("as it is typed in")
    class AsItIsTypedIn {

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, area", "MATERIAL_DARK, area", "R3_2010, area", "MATERIAL, text-box", "R3_2010, text-box",
                "MATERIAL, code-area", "R3_2010, code-area"})
        @DisplayName("the whole line with the cursor is seen as lines are added, and as the cursor goes up and down them")
        void followsTheCursor(GuiLook look, String style) {
            startsWithAnArea(look, style);

            typesLines(15);
            assertThat(answerTo("sees-beginning")).isEqualTo("#(false)");
            for (int pressed = 0; pressed < 15; pressed++) {
                press("up");
                assertThat(answerTo("sees-line")).isEqualTo("#(true)");
            }
            assertThat(answerTo("sees-beginning")).isEqualTo("#(true)");
            for (int pressed = 0; pressed < 15; pressed++) {
                press("down");
                assertThat(answerTo("sees-line")).isEqualTo("#(true)");
            }
        }

        @ParameterizedTest(name = "{1} high in the look {0}")
        @CsvSource({"MATERIAL, 40", "MATERIAL, 60", "R3_2010, 20", "R3_2010, 40"})
        @DisplayName("so it is in one with room for hardly more than a line")
        void followsTheCursorWhereThereIsLittleRoom(GuiLook look, int high) {
            start(look);
            answerTo("w: view/no-wait [one: text-box 300x" + high + "] one: named 'one box: box-of one focus box");

            typesLines(5);
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("the scrollbar's thumb is as much of the bar as the area is of its text")
        void theThumbIsInProportion(GuiLook look) {
            startsWithAnArea(look, "area");
            answerTo("bar: second one/faces thumb: does [bar/facets/knob-size/y] whole: thumb");

            type('a');
            assertThat(answerTo("equal? whole thumb")).isEqualTo("#(true)");
            typesLines(9);
            assertThat(answerTo("""
                    text-high: 10 * line-high
                    reduce [thumb < (whole * 100 / text-high + 1) thumb > (whole * 100 / text-high * 0.75)]"""))
                    .isEqualTo("[#(true) #(true)]");
        }
    }

    @Nested
    @DisplayName("and the room around its text")
    class TheRoomAroundItsText {

        private DrawingCommand.Text paintTextWithCursor() {
            answerTo("show w");
            return onlooker.painted.stream().filter(DrawingCommand.Text.class::isInstance)
                    .map(DrawingCommand.Text.class::cast)
                    .filter(text -> text.text().caret().isPresent())
                    .findFirst().orElseThrow();
        }

        private int number(String source) {
            return (int) Math.round(Double.parseDouble(answerTo("to decimal! " + source)));
        }

        private void isKeptClearDown(int above, int below) {
            DrawingCommand.Text text = paintTextWithCursor();
            int top = text.where().down() - number("box/gob/pane/1/offset/y");
            ClipRectangle seen = text.where().clip();
            assertThat(seen.down() - top).as("above").isEqualTo(above);
            assertThat(top + number("box/gob/size/y") - seen.down() - seen.high()).as("below").isEqualTo(below);
        }

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, area", "MATERIAL_DARK, text-box", "R3_2010, area", "MATERIAL, code-area",
                "MATERIAL, area options [min-size: 300x78 max-size: 300x78]",
                "MATERIAL, area options [min-size: 300x90 max-size: 300x90]"})
        @DisplayName("stays clear above and below it, before it is scrolled, at its end, in its middle and at its beginning")
        void staysClearAboveAndBelow(GuiLook look, String style) {
            start(look);
            answerTo("w: view/no-wait [one: " + style + "] one: named 'one box: box-of one focus box");
            int above = number("second get in select box/gob/pane/1/text 'para 'origin");
            int below = number("second get in select box/gob/pane/1/text 'para 'margin");
            type('M');
            isKeptClearDown(above, below);

            for (int line = 0; line < 12; line++) {
                type(ENTER);
                type('M');
            }
            isKeptClearDown(above, below);
            for (int pressed = 0; pressed < 12; pressed++) {
                press("up");
                isKeptClearDown(above, below);
            }
        }

        @ParameterizedTest(name = "{1} high in the look {0}")
        @CsvSource({"MATERIAL, 40", "MATERIAL, 50", "R3_2010, 20"})
        @DisplayName("is less where there is room for hardly more than a line, and the line is drawn whole")
        void isLessInAShortOne(GuiLook look, int high) {
            start(look);
            answerTo("w: view/no-wait [one: text-box 300x" + high + "] one: named 'one box: box-of one focus box");
            for (int line = 0; line < 5; line++) {
                type('M');
                type(ENTER);
            }
            type('M');

            DrawingCommand.Text text = paintTextWithCursor();
            ClipRectangle seen = text.where().clip();
            int lineTop = text.where().down() + number("second caret-xy? box/gob/pane/1");
            assertThat(seen.down()).isLessThanOrEqualTo(lineTop);
            assertThat(seen.down() + seen.high()).isGreaterThanOrEqualTo(lineTop + number("line-high"));
        }

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, field", "R3_2010, field", "MATERIAL, password-field"})
        @DisplayName("stays clear at the sides of a field's, whose cursor is drawn whole")
        void staysClearAtTheSides(GuiLook look, String style) {
            start(look);
            answerTo("w: view/no-wait [one: " + style + "] one: named 'one box: one focus box");
            int before = number("first get in select box/gob/pane/1/text 'para 'origin");
            int after = number("first get in select box/gob/pane/1/text 'para 'margin");
            for (int typed = 0; typed < 60; typed++) {
                type('M');
            }

            DrawingCommand.Text text = paintTextWithCursor();
            int left = text.where().across() - number("box/gob/pane/1/offset/x");
            int right = left + number("box/gob/size/x");
            ClipRectangle seen = text.where().clip();
            PlacedText.PlacedCaret caret = text.text().caret().orElseThrow();
            assertThat(text.where().across()).isLessThan(left);
            assertThat(seen.across() - left).isEqualTo(before);
            assertThat(right - seen.across() - seen.wide()).isBetween(after - 2, after);
            assertThat(caret.across() + caret.wide()).isLessThanOrEqualTo(seen.across() + seen.wide());

            press("home");
            caret = paintTextWithCursor().text().caret().orElseThrow();
            assertThat(caret.across()).isGreaterThanOrEqualTo(seen.across());
        }
    }

    @Nested
    @DisplayName("once a script changes its text, or the keys come back to it")
    class OnceAScriptChangesIt {

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, area", "R3_2010, area", "MATERIAL, text-box", "R3_2010, text-box"})
        @DisplayName("shorter text is seen, in an area that was scrolled")
        void showsShorterText(GuiLook look, String style) {
            startsWithAnArea(look, style);
            typesLines(15);

            answerTo("set-face one {short}");
            assertThat(answerTo("reduce [sees-line sees-beginning]")).isEqualTo("[#(true) #(true)]");
        }

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, area", "R3_2010, area", "MATERIAL, text-box", "R3_2010, text-box"})
        @DisplayName("an area that is cleared is at its beginning, and is typed in again")
        void isAtItsBeginningOnceCleared(GuiLook look, String style) {
            startsWithAnArea(look, style);
            typesLines(15);

            answerTo("do-style box 'on-clear none");
            assertThat(answerTo("reduce [sees-line sees-beginning]")).isEqualTo("[#(true) #(true)]");
            typesLines(3);
        }

        @ParameterizedTest(name = "a {1} in the look {0}")
        @CsvSource({"MATERIAL, area", "R3_2010, area", "MATERIAL, text-box", "R3_2010, text-box"})
        @DisplayName("longer text is shown where the cursor is, in an area being typed in")
        void showsTheCursorInLongerText(GuiLook look, String style) {
            startsWithAnArea(look, style);

            answerTo("set-face one append/dup copy {} {line^/} 30");
            assertThat(answerTo("sees-line")).isEqualTo("#(true)");
            type('a');
            assertThat(answerTo("sees-line")).isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("longer text is shown from its beginning, in an area that is not")
        void showsTheBeginningOfLongerText(GuiLook look) {
            startsWithAnArea(look, "area");

            answerTo("focus named 'two set-face one append/dup copy {} {line^/} 30");
            assertThat(answerTo("sees-beginning")).isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "in the look {0}")
        @EnumSource(GuiLook.class)
        @DisplayName("the line with the cursor is seen when the keys come back to an area that is scrolled")
        void showsTheCursorWhenTheKeysComeBack(GuiLook look) {
            startsWithAnArea(look, "area");
            typesLines(15);

            answerTo("focus named 'two focus box");
            assertThat(answerTo("sees-line")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("and it is as large as it is told to be")
    class AsLargeAsItIsTold {

        private void isGiven(GuiLook look, String layout, int wide, int high) {
            start(look);
            answerTo("w: view/no-wait [group 1 [one: " + layout + " two: field]] one: named 'one below: named 'two");
            assertThat(answerTo("""
                    near: func [size [pair!] wanted [pair!]] [
                        true? all [1 > abs size/x - wanted/x 1 > abs size/y - wanted/y]
                    ]
                    under: below/gob/offset/y - one/gob/offset/y - one/gob/size/y
                    reduce [near one/gob/size @size under >= 0 under < 20]""".replace("@size", wide + "x" + high)))
                    .as(layout + " is " + answerTo("one/gob/size"))
                    .isEqualTo("[#(true) #(true) #(true)]");
        }

        @ParameterizedTest(name = "{1} in the look {0}")
        @CsvSource({
                "MATERIAL, area 200x100", "R3_2010, area 200x100",
                "MATERIAL, area options [size: 200x100]", "R3_2010, area options [size: 200x100]",
                "MATERIAL, area options [max-size: 200x100]", "R3_2010, area options [max-size: 200x100]",
                "MATERIAL, area options [min-size: 200x100 max-size: 200x100 size: 200x100]",
                "MATERIAL, code-area 200x100", "MATERIAL, info-area 200x100", "MATERIAL, text-list [{a}] options [size: 200x100]",
                "MATERIAL, text-list options [size: 200x100]", "MATERIAL, text-box options [size: 200x100]"})
        @DisplayName("an area, or a list, shorter than its style is")
        void isShorter(GuiLook look, String layout) {
            isGiven(look, layout, 200, 100);
        }

        @ParameterizedTest(name = "{1} in the look {0}")
        @CsvSource({"MATERIAL, area 400x300", "R3_2010, area 400x300", "MATERIAL, area options [size: 400x300]",
                "R3_2010, area options [size: 400x300]", "MATERIAL, area options [min-size: 400x300]"})
        @DisplayName("and taller")
        void isTaller(GuiLook look, String layout) {
            isGiven(look, layout, 400, 300);
        }
    }
}
