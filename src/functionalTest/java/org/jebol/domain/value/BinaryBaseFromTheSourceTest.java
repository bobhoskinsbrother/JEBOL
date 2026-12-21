package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BinaryBaseFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Nested
    @DisplayName("which notation the option asks for")
    class TheNotation {

        @Test
        @DisplayName("two, sixteen and sixty-four each name themselves but sixteen")
        void namesEachBaseButSixteen() {
            assertThat(answerTo("""
                    collect [
                        foreach base [2 16 64][
                            system/options/binary-base: base
                            keep mold #{FFAA}
                        ]
                        system/options/binary-base: 16
                    ]""")).isEqualTo("""
                    ["2#{1111111110101010}" "#{FFAA}" "64#{/6o=}"]""");
        }

        @Test
        @DisplayName("FORM ignores it, because forming asks for the digits")
        void formIgnoresIt() {
            assertThat(answerTo("""
                    system/options/binary-base: 2
                    answer: form #{FFAA}
                    system/options/binary-base: 16
                    answer""")).isEqualTo("\"FFAA\"");
        }

        @Test
        @DisplayName("and a bitset follows it too, being molded by the same code")
        void appliesToABitsetToo() {
            assertThat(answerTo("""
                    system/options/binary-base: 2
                    answer: mold #(bitset! #{FF})
                    system/options/binary-base: 16
                    answer""")).isEqualTo("\"#(bitset! 2#{11111111})\"");
        }
    }

    @Nested
    @DisplayName("where each base breaks its lines")
    class TheLineBreaks {

        private String moldAtBase(int base, int bytes) {
            return answerTo(String.format("""
                    system/options/binary-base: %d
                    bin: copy #{}
                    repeat i %d [append bin 255]
                    answer: mold bin
                    system/options/binary-base: 16
                    answer""", base, bytes));
        }

        @Test
        @DisplayName("sixteen stays on one line up to thirty-two bytes")
        void keepSixteenOnOneLineUpToThirtyTwo() {
            assertThat(moldAtBase(16, 32)).doesNotContain("\n");
            assertThat(moldAtBase(16, 33)).contains("\n");
        }

        @Test
        @DisplayName("two stays on one line up to eight")
        void keepTwoOnOneLineUpToEight() {
            assertThat(moldAtBase(2, 8)).doesNotContain("\n");
            assertThat(moldAtBase(2, 9)).contains("\n");
        }

        @Test
        @DisplayName("and sixty-four up to sixty-four, though its runs are forty-eight")
        void sixtyFourBreaksAtSixtyFour() {
            assertThat(moldAtBase(64, 48)).doesNotContain("\n");
            assertThat(moldAtBase(64, 64)).doesNotContain("\n");
            assertThat(moldAtBase(64, 65)).contains("\n");
        }

        @Test
        @DisplayName("MOLD/FLAT breaks nothing, whatever the base")
        void vanishUnderFlat() {
            assertThat(answerTo("""
                    system/options/binary-base: 2
                    bin: copy #{}
                    repeat i 40 [append bin 255]
                    answer: mold/flat bin
                    system/options/binary-base: 16
                    answer""")).doesNotContain("\n");
        }

        @Test
        @DisplayName("exactly eight bytes in base two come back a digit short")
        void eightBytesInBaseTwoLoseADigit() {
            assertThat(moldAtBase(2, 8))
                    .isEqualTo("{2#{" + "1".repeat(63) + "}}");
            assertThat(moldAtBase(2, 7))
                    .isEqualTo("{2#{" + "1".repeat(56) + "}}");
        }
    }

    @Nested
    @DisplayName("MOLD/PART, which cuts the bytes before encoding them")
    class TheLimit {

        @Test
        @DisplayName("eight characters of each base")
        void eightCharactersOfEachBase() {
            assertThat(answerTo("""
                    collect [
                        foreach base [2 16 64][
                            system/options/binary-base: base
                            keep mold/part #{FFFFFFFFFFFFFFFFFFFF} 8
                        ]
                        system/options/binary-base: 16
                    ]""")).isEqualTo("""
                    ["2#{11111" "#{FFFFFF" "64#{////"]""");
        }

        @Test
        @DisplayName("and a limit past the end is the whole thing")
        void takesTheWholeThingPastTheEnd() {
            assertThat(answerTo("""
                    mold/part #{FFAA} 100""")).isEqualTo("\"#{FFAA}\"");
        }

        @Test
        @DisplayName("a limit of nothing is nothing")
        void takesNothingAtNothing() {
            assertThat(answerTo("""
                    mold/part #{FFAA} 0""")).isEqualTo("\"\"");
        }
    }
}
