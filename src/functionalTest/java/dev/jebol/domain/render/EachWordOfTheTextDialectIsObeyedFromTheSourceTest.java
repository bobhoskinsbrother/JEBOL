package dev.jebol.domain.render;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.TheCarriedFont;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EachWordOfTheTextDialectIsObeyedFromTheSourceTest {

    private static final double WIDE = 200;

    private final Interpreter interpreter = AnInterpreter.withBounds(
            Bounds.standard().grant(HostService.WINDOWS));

    private PaintList paint(String richText) {
        String source = String.format("""
                labelled: make gob! [size: 200x100]
                labelled/text: [%s]
                labelled""", richText);
        interpreter.defineNewWordsIn(source);
        return PaintList.of((GobValue) interpreter.run(source).value());
    }

    private PaintInstruction.Writing write(String richText) {
        List<PaintInstruction> painted = paint(richText).instructions();
        assertThat(painted).hasSize(1);
        return (PaintInstruction.Writing) Lists.first(painted);
    }

    private TextRun findRunSaying(String text, String richText) {
        return write(richText).runs().stream().filter(run -> run.text().equals(text)).findFirst().orElseThrow();
    }

    private PlacedText place(String richText) {
        return PlacedText.of(write(richText), TheCarriedFont.measurement());
    }

    private PlacedText.PlacedPiece findPieceSaying(String text, String richText) {
        return place(richText).lines().stream().flatMap(line -> line.pieces().stream())
                .filter(piece -> piece.text().equals(text)).findFirst().orElseThrow();
    }

    private List<DrawingCommand.Fill> findFilled(String richText) {
        return paint(richText).calls(TheCarriedFont.measurement()).stream()
                .filter(DrawingCommand.Fill.class::isInstance)
                .map(DrawingCommand.Fill.class::cast).collect(Lists.snapshot());
    }

    @Nested
    @DisplayName("bold, italic and underline")
    class Styles {

        @ParameterizedTest
        @ValueSource(strings = {"bold", "b", "bold on", "bold true", "bold #(true)", "bold yes"})
        @DisplayName("are on when the word stands alone or with a true value")
        void turnsOn(String command) {
            assertThat(findRunSaying("x", command + " {x}").bold()).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"off", "false", "#(false)", "no"})
        @DisplayName("and off with a false one")
        void turnsOff(String off) {
            assertThat(findRunSaying("x", "bold bold " + off + " {x}").bold()).isFalse();
            assertThat(findRunSaying("x", "i i " + off + " {x}").italic()).isFalse();
            assertThat(findRunSaying("x", "u underline " + off + " {x}").underlined()).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "underline", "u", "font #(object! [style: underline])", "font #(object! [style: [bold underline]])"})
        @DisplayName("an underline is a bar under the string and no other, in its colour")
        void drawsABarUnderTheString(String command) {
            String text = "{before} 255.0.0 " + command + " {under}";
            PlacedText.PlacedPiece under = findPieceSaying("under", text);

            List<DrawingCommand.Fill> filled = findFilled(text);

            assertThat(filled).hasSize(1);
            assertThat(Lists.first(filled).colour()).isEqualTo(new Colour(255, 0, 0));
            PathStep.MoveTo corner = (PathStep.MoveTo) Lists.first(Lists.first(filled).path());
            assertThat(corner.across()).isCloseTo(under.across(), within(0.01));
            assertThat(corner.down()).isGreaterThan(under.baseline());
        }

        @Test
        @DisplayName("nothing is drawn under a string that is not underlined")
        void drawsNoBarWithoutTheWord() {
            assertThat(findFilled("{plain}")).isEmpty();
        }

        @Test
        @DisplayName("the shadow of an underlined string is underlined as well")
        void underlinesTheShadow() {
            assertThat(findFilled("shadow 2x2 0.0.255 1 255.0.0 u {x}"))
                    .extracting(DrawingCommand.Fill::colour)
                    .containsExactly(new Colour(0, 0, 255), new Colour(255, 0, 0));
        }
    }

    @Nested
    @DisplayName("newline, center, left and right")
    class Lines {

        @ParameterizedTest
        @ValueSource(strings = {"newline", "nl"})
        @DisplayName("newline ends the line")
        void endsTheLine(String newline) {
            String text = "{one} " + newline + " {two}";

            assertThat(place(text).lines()).hasSize(2);
            assertThat(findPieceSaying("two", text).baseline())
                    .isGreaterThan(findPieceSaying("one", text).baseline());
            assertThat(findPieceSaying("two", text).across()).isEqualTo(findPieceSaying("one", text).across());
        }

        @Test
        @DisplayName("center, left and right place the lines after them, each line its own way")
        void placesEachLineItsOwnWay() {
            String text = "center {mm} newline right {mm.} newline left {mm..}";
            double wide = TheCarriedFont.measurement().textExtent(findRunSaying("mm", text)).wide();
            double wideOfRight = TheCarriedFont.measurement().textExtent(findRunSaying("mm.", text)).wide();

            assertThat(findPieceSaying("mm", text).across()).isCloseTo((WIDE - wide) / 2, within(0.01));
            assertThat(findPieceSaying("mm.", text).across()).isCloseTo(WIDE - 2 - wideOfRight, within(0.01));
            assertThat(findPieceSaying("mm..", text).across()).isEqualTo(2);
        }

        @Test
        @DisplayName("a para after one of them decides again")
        void aParaDecidesAgain() {
            assertThat(findPieceSaying("mm", "right para #(object! [origin: 0x0]) {mm}").across()).isZero();
        }

        @Test
        @DisplayName("a caret stands on the line that newline began, where center placed it")
        void placesTheCaretOnItsLine() {
            String text = "{one} newline center {two} caret #(object! [caret: [4 1]])";
            PlacedText placed = place(text);

            PlacedText.PlacedCaret caret = placed.caret().orElseThrow();
            assertThat(caret.across()).isCloseTo(findPieceSaying("two", text).across(), within(0.01));
            assertThat(caret.top()).isGreaterThan(findPieceSaying("one", text).baseline());
        }
    }

    @Nested
    @DisplayName("scroll and shadow")
    class Moved {

        @ParameterizedTest
        @ValueSource(strings = {"scroll -5x-10", "para #(object! [scroll: -5x-10])"})
        @DisplayName("scroll moves the text by its pair")
        void movesTheText(String scroll) {
            PlacedText.PlacedPiece still = findPieceSaying("x", "{x}");
            PlacedText.PlacedPiece moved = findPieceSaying("x", scroll + " {x}");

            assertThat(moved.across()).isEqualTo(still.across() - 5);
            assertThat(moved.baseline()).isEqualTo(still.baseline() - 10);
        }

        @ParameterizedTest
        @ValueSource(strings = {"shadow 2x3 0.0.255 4", "shadow 0.0.255 2x3",
                "font #(object! [shadow: [2x3 0.0.255 4]])"})
        @DisplayName("a shadow has its offset and its colour, and leaves the text its own")
        void castsAShadowInItsColour(String shadow) {
            String text = "255.0.0 size 20 " + shadow + " {x}";

            PlacedText.PlacedPiece written = findPieceSaying("x", text);
            assertThat(place(text).shadows()).singleElement().satisfies(shadowed -> {
                assertThat(shadowed.text()).isEqualTo("x");
                assertThat(shadowed.across()).isEqualTo(written.across() + 2);
                assertThat(shadowed.baseline()).isEqualTo(written.baseline() + 3);
                assertThat(shadowed.font().colour()).isEqualTo(new Colour(0, 0, 255));
                assertThat(shadowed.font().size()).isEqualTo(20);
            });
            assertThat(findRunSaying("x", text).colour()).isEqualTo(new Colour(255, 0, 0));
            assertThat(findRunSaying("x", text).size()).isEqualTo(20);
        }

        @Test
        @DisplayName("a shadow that says no colour is black")
        void castsABlackShadow() {
            assertThat(findRunSaying("x", "shadow 1x1 {x}").shadow())
                    .contains(new TextShadow(1, 1, Colour.BLACK));
        }

        @Test
        @DisplayName("a shadow falls under the strings after it and no others, until the word stands alone")
        void castsAShadowUnderTheStringsAfterIt() {
            assertThat(place("{before} shadow 1x1 {under} shadow {after}").shadows())
                    .extracting(PlacedText.PlacedPiece::text).containsExactly("under");
        }
    }

    @Nested
    @DisplayName("drop")
    class Drop {

        @ParameterizedTest(name = "{0} leaves size {1}, bold {2}")
        @CsvSource(delimiter = '|', value = {
                "drop    | 30 | false",
                "drop 1  | 30 | false",
                "drop 2  | 20 | false",
                "drop 9  | 12 | false",
                "drop 0  | 30 | true",
        })
        @DisplayName("takes back the last settings, one when it says no number")
        void takesBackTheLastSettings(String drop, double size, boolean bold) {
            TextRun after = findRunSaying("x", "size 20 size 30 bold " + drop + " {x}");

            assertThat(after.size()).isEqualTo(size);
            assertThat(after.bold()).isEqualTo(bold);
        }
    }

    @Nested
    @DisplayName("a word that is not the dialect's")
    class Variables {

        @Test
        @DisplayName("stands for the value it holds")
        void standsForItsValue() {
            String variables = "said: {hello} tint: 1.2.3 big: 40 loud?: true";
            interpreter.defineNewWordsIn(variables);
            interpreter.run(variables);

            TextRun written = findRunSaying("hello", "tint size big bold loud? said");

            assertThat(written.colour()).isEqualTo(new Colour(1, 2, 3));
            assertThat(written.size()).isEqualTo(40);
            assertThat(written.bold()).isTrue();
        }

        @Test
        @DisplayName("and one that holds nothing is passed over")
        void passesOverAWordWithNoValue() {
            assertThat(write("nothing-holds-this {x}").runs()).extracting(TextRun::text).containsExactly("x");
        }
    }
}
