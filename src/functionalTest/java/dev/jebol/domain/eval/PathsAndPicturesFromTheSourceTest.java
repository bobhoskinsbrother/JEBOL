package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PathsAndPicturesFromTheSourceTest {

    private static final String THREE_PIXELS = "img: make image! [3x1 #{010101020202030303}] ";

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String refusalOf(String source) {
        return answerTo("refused: try [" + source + "] either error? :refused [reduce [refused/id refused/arg1]] ['nothing]");
    }

    @Nested
    @DisplayName("a paren in a path that writes")
    class AParenInAPath {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "x: make image! 2x2 x/1/(turn): 5",
                "x: make gob! [size: 5x5] x/size/(turn): 5",
                "x: make gob! [size: 5x5] x/color: 1.2.3 x/color/(turn): 5",
                "x: 1.2.3 x/(turn): 5",
                "x: 2x3 x/(turn): 5",
                "x: 10:20:30 x/(turn): 5",
                "x: {abc} x/(turn): #{61}",
                "x: make struct! [a [uint8! [3]]] x/a/(turn): 5"})
        @DisplayName("runs once")
        void runsOnce(String write) {
            assertThat(answerTo("turns: 0 turn: func [][turns: turns + 1 1] try [" + write + "] turns")).isEqualTo("1");
        }
    }

    @Nested
    @DisplayName("a path that writes")
    class APathThatWrites {

        @Test
        @DisplayName("changes one place of an array a struct holds")
        void writesPlaceOfStructsArray() {
            assertThat(answerTo("s: make struct! [a [uint8! [3]]] s/a/1: 5 s/a/3: 7 to block! s/a")).isEqualTo("[5 0 7]");
        }

        @Test
        @DisplayName("changes one part of a colour and a size in a gob")
        void writesPartOfGobsField() {
            assertThat(answerTo("""
                    g: make gob! [size: 5x6 color: 1.2.3] g/size/x: 9 g/color/1: 8 reduce [g/size g/color]"""))
                    .isEqualTo("[9x6 8.2.3.255]");
        }

        @Test
        @DisplayName("sets a field named by a word that holds its name")
        void writesFieldNamedByWord() {
            assertThat(answerTo("g: make gob! [size: 5x5] which: 'color g/:which: 1.2.3 g/color")).isEqualTo("1.2.3.255");
        }

        @Test
        @DisplayName("counts an image's pixels from where the image stands")
        void writesPixelFromPosition() {
            assertThat(answerTo(THREE_PIXELS + "at-two: next img at-two/1: 9.9.9 img/2")).isEqualTo("9.9.9.255");
            assertThat(answerTo(THREE_PIXELS + "at-three: skip img 2 at-three/-1: 8.8.8 img/2")).isEqualTo("8.8.8.255");
        }

        @ParameterizedTest(name = "{0} {1}")
        @CsvSource(delimiter = '|', value = {
                "rgb: 1.2.3 | #{010203010203}",
                "bgra: 1.2.3.4 | #{030201030201}",
                "argb: 1.2.3.4 | #{020304020304}",
                "abgr: 1.2.3.4 | #{040302040302}"})
        @DisplayName("writes the channels in the order the field names")
        void writesChannelsInOrder(String write, String colours) {
            assertThat(answerTo("img: make image! 2x1 img/" + write + " img/rgb")).isEqualTo(colours);
        }
    }

    @Nested
    @DisplayName("an image as a series")
    class AnImageAsASeries {

        @Test
        @DisplayName("CLEAR takes the pixels from where it stands")
        void clearsFromPosition() {
            assertThat(answerTo(THREE_PIXELS + "clear next img length? img")).isEqualTo("1");
        }

        @Test
        @DisplayName("a position left past its tail is the tail")
        void standsAtTailAfterClear() {
            assertThat(answerTo(THREE_PIXELS + "left: tail img clear img reduce [index? left length? left tail? left]"))
                    .isEqualTo("[1 0 #(true)]");
        }

        @Test
        @DisplayName("PAST? is not asked of one")
        void refusesPast() {
            assertThat(refusalOf("past? make image! 2x2")).startsWith("[cannot-use ");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "change/dup img 1.2.3 2147483647", "append/dup img 1.2.3 2147483647", "insert/dup img 1.2.3 2147483647"})
        @DisplayName("more pixels than memory holds is no-memory, and the script goes on")
        void refusesHugeRepeat(String change) {
            assertThat(refusalOf(THREE_PIXELS + change)).isIn("[no-memory _]", "nothing");
            assertThat(answerTo("1 + 1")).isEqualTo("2");
        }

        @Test
        @DisplayName("two of different sizes are not equal")
        void comparesSizes() {
            assertThat(answerTo("equal? make image! 2x1 make image! 1x2")).isEqualTo("#(false)");
        }
    }

    @Nested
    @DisplayName("a gob's panes")
    class AGobsPanes {

        private static final String THREE_PANES = """
                g: make gob! [size: 9x9]
                append g reduce [a: make gob! [size: 1x1] b: make gob! [size: 2x2] c: make gob! [size: 3x3]]
                """;

        @Test
        @DisplayName("LAST gives the last pane wherever the gob stands")
        void findsLastPane() {
            assertThat(answerTo(THREE_PANES + "reduce [same? c last g same? c last next g]")).isEqualTo("[#(true) #(true)]");
        }

        @Test
        @DisplayName("a pane added while it stands in another gob leaves that one")
        void movesPane() {
            assertThat(answerTo(THREE_PANES + "other: make gob! [] append other b reduce [length? g length? other same? other b/parent]"))
                    .isEqualTo("[2 1 #(true)]");
        }

        @Test
        @DisplayName("FORM writes one as MOLD does")
        void formsAsMolded() {
            assertThat(answerTo("g: make gob! [size: 5x5] equal? form g mold g")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("a position its series no longer reaches")
    class APositionPastTheTail {

        private static final String LEFT_BEHIND = "s: copy [1 2 3] left: tail s clear s ";

        @Test
        @DisplayName("tells where it was left")
        void tellsWhereItWasLeft() {
            assertThat(answerTo(LEFT_BEHIND + "reduce [index? left past? left tail? left length? left]"))
                    .isEqualTo("[4 #(true) #(true) 0]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"append left 7", "insert left 7", "change left 7"})
        @DisplayName("writes at the tail")
        void writesAtTail(String write) {
            assertThat(answerTo(LEFT_BEHIND + write + " s")).isEqualTo("[7]");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"copy left", "take/part left 2", "sort left", "reverse left", "remove left", "copy/part left -1"})
        @DisplayName("has nothing to give")
        void givesNothing(String read) {
            assertThat(answerTo(LEFT_BEHIND + read + " s")).isEqualTo("[]");
        }
    }
}
