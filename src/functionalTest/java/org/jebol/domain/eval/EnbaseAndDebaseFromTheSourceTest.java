package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class EnbaseAndDebaseFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdFrom(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    private static String makeBytesOfLength(int count) {
        return "(b: copy #{} loop " + count + " [append b 255] b)";
    }

    @Nested
    @DisplayName("the newline goes before each line, not after")
    class TheLineBreaking {

        @ParameterizedTest(name = "base {0}, {1} bytes")
        @CsvSource({
                "2,  8,  false",
                "2,  9,  true",
                "16, 31, false",
                "16, 32, true",
                "64, 45, false",
                "64, 48, true",
        })
        @DisplayName("a break appears only once the input is long enough, counted in bytes")
        void breaksOnlyOnceTheInputIsLongEnough(
                int base, int count, boolean broken) {

            assertThat(answerTo(
                    "true? find enbase " + makeBytesOfLength(count) + " " + base + " newline"))
                    .as("base %d at %d bytes", base, count)
                    .isEqualTo(broken ? "#(true)" : "#(false)");
        }

        @ParameterizedTest(name = "base {0}")
        @ValueSource(ints = {2, 16, 64})
        @DisplayName("and when it does appear, the answer starts with it")
        void startsTheAnswerWithTheBreak(int base) {
            assertThat(answerTo(
                    "newline = first enbase " + makeBytesOfLength(64) + " " + base))
                    .as("base %d", base)
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an input that divides exactly ends with one too")
        void endsWithABreakWhenTheInputDividesExactly() {
            assertThat(answerTo(
                    "newline = last enbase " + makeBytesOfLength(32) + " 16"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("except base 2 at exactly eight bytes, which the C takes back")
        void exceptBaseTwoAtExactlyEightBytes() {
            assertThat(answerTo(
                    "(enbase " + makeBytesOfLength(8) + " 2) = {" + "1".repeat(64) + "}"))
                    .isEqualTo("#(true)");
        }

        @ParameterizedTest(name = "base {0}")
        @ValueSource(ints = {2, 16, 64})
        @DisplayName("and /FLAT has none of it")
        void breaksNothingForFlat(int base) {
            assertThat(answerTo(
                    "true? find enbase/flat " + makeBytesOfLength(64) + " " + base
                            + " newline"))
                    .as("base %d", base)
                    .isEqualTo("#(false)");
        }
    }

    @Nested
    @DisplayName("/PART may name a position, and it may be behind where we stand")
    class ThePartThatReachesBack {

        @Test
        @DisplayName("a position ahead bounds the span forwards")
        void boundsForwardsToAPositionAhead() {
            assertThat(answerTo("enbase/part s: \"abcd\" 64 skip s 2"))
                    .isEqualTo("\"YWI=\"");
            assertThat(answerTo("mold debase/part s: \"YWI=XXXX\" 64 find s #\"X\""))
                    .isEqualTo("\"#{6162}\"");
        }

        @Test
        @DisplayName("and a position behind names the run leading up to it")
        void takesTheRunUpToAPositionBehind() {
            assertThat(answerTo("enbase/part s: tail \"abcd\" 64 skip s -2"))
                    .isEqualTo("\"Y2Q=\"");
            assertThat(answerTo("""
                    mold debase/part s: tail "XXXYWI=" 64 find/tail/reverse s #"X\""""))
                    .isEqualTo("\"#{6162}\"");
        }

        @Test
        @DisplayName("a negative count says the same thing the shorter way")
        void takesTheSameRunForANegativeCount() {
            assertThat(answerTo("enbase/part s: tail \"abcd\" 64 -2"))
                    .isEqualTo("\"Y2Q=\"");
            assertThat(answerTo("mold debase/part s: tail \"XXXYWI=\" 64 -4"))
                    .isEqualTo("\"#{6162}\"");
        }

        @Test
        @DisplayName("and it is clamped to what is actually behind, which at the head is none")
        void isClampedToWhatIsActuallyBehind() {
            assertThat(answerTo("enbase/part s: \"abcd\" 64 -2")).isEqualTo("\"\"");
            assertThat(answerTo("enbase/part s: skip \"abcd\" 1 64 -9"))
                    .isEqualTo("\"YQ==\"");
        }
    }

    @Nested
    @DisplayName("/URL swaps two characters and drops the padding")
    class TheUrlVariant {

        @Test
        @DisplayName("where the plain alphabet pads, the URL one stops")
        void leavesOffThePadding() {
            assertThat(answerTo("enbase \"a\" 64")).isEqualTo("\"YQ==\"");
            assertThat(answerTo("enbase \"aa\" 64")).isEqualTo("\"YWE=\"");
            assertThat(answerTo("enbase/url \"a\" 64")).isEqualTo("\"YQ\"");
            assertThat(answerTo("enbase/url \"aa\" 64")).isEqualTo("\"YWE\"");
        }

        @Test
        @DisplayName("and a full group needs no padding either way, so the two agree")
        void agreesOnAFullGroup() {
            assertThat(answerTo("(enbase \"abc\" 64) = (enbase/url \"abc\" 64)"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the decoder reads its own output back, padded or not")
        void readsItsOwnOutputBack() {
            assertThat(answerTo("""
                    key: "qL8R4QIcQ_ZsRqOAbeRfcZhilN_MksRtDaErMA"
                    bin: debase/url key 64
                    reduce [binary? bin  key = enbase/url bin 64]"""))
                    .isEqualTo("[#(true) #(true)]");
        }
    }
}
