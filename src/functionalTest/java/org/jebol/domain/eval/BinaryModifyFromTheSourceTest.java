package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BinaryModifyFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdOf(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    @Nested
    @DisplayName("a binary into a binary")
    class FromABinary {

        @Test
        @DisplayName("the bytes go in as they are")
        void putsTheBytesInAsTheyAre() {
            assertThat(answerTo("#{0102} = append #{01} #{02}")).isEqualTo("#(true)");
            assertThat(answerTo("#{0201} = head insert #{01} #{02}")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("APPEND ignores the position and INSERT does not")
        void ignoresThePositionOnlyForAppend() {
            assertThat(answerTo("#{0102} = append next #{01} #{02}"))
                    .as("APPEND always writes at the end")
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{0102} = head insert next #{01} #{02}"))
                    .as("INSERT writes where the position is")
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("/part counts bytes when the source is a binary")
        void partCountsBytes() {
            assertThat(answerTo("#{01} = append/part #{} #{0102} 1")).isEqualTo("#(true)");
            assertThat(answerTo("#{0100} = head insert/part #{00} #{0102} 1"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a binary appended to itself doubles rather than looping")
        void doublesWhenAppendedToItself() {
            assertThat(answerTo("b: #{FF} #{FFFF} = append b b")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("text into a binary")
    class FromText {

        @Test
        @DisplayName("an ASCII character is one byte")
        void putsAnAsciiCharacterInAsOneByte() {
            assertThat(answerTo("#{0001} = append #{00} \"^(01)\"")).isEqualTo("#(true)");
            assertThat(answerTo("#{0100} = head insert #{00} \"^(01)\"")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a character above ASCII is its UTF-8 bytes")
        void putsAWideCharacterInAsItsUtf8Bytes() {
            assertThat(answerTo("#{00E28690} = append #{00} \"^(2190)\""))
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{E2869000} = head insert #{00} \"^(2190)\""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a file goes in as UTF-8 too, without its percent sign")
        void putsAFileInAsUtf8WithoutItsPercentSign() {
            assertThat(answerTo("#{616263} = append #{} %abc")).isEqualTo("#(true)");
            assertThat(answerTo("#{C3A162} = append #{} %áb"))
                    .as("the accented letter is two bytes")
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{61626300} = head insert #{00} %abc")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a character value goes the same way as a string of one")
        void encodesACharacterValueLikeAStringOfOne() {
            assertThat(answerTo("#{0001} = append #{00} #\"^(01)\"")).isEqualTo("#(true)");
            assertThat(answerTo("#{00E28690} = append #{00} #\"^(2190)\""))
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{E2869000} = head insert #{00} #\"^(2190)\""))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("/part on a character changes nothing, however large")
        void ignoresPartOnACharacter() {
            assertThat(answerTo("#{0001} = append/part #{00} #\"^(01)\" 10"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{00E28690} = append/part #{00} #\"^(2190)\" 10"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("/part counts characters of the source, not bytes of the answer")
        void partCountsCharacters() {
            assertThat(answerTo("#{01} = append/part #{} \"^(01)^(02)\" 1"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{E28690} = append/part #{} \"^(2190)\" 1"))
                    .as("one character, and it is three bytes")
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{E2869000} = head insert/part #{00} \"^(2190)\" 1"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an empty string adds nothing")
        void addsNothingForAnEmptyString() {
            assertThat(answerTo("#{00} = append #{00} \"\"")).isEqualTo("#(true)");
            assertThat(answerTo("#{00} = append/part #{00} \"ab\" 0")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("Join_Binary: a block into a binary")
    class FromABlock {

        @Test
        @DisplayName("each item is converted and the results run together")
        void convertsEachItemAndRunsThemTogether() {
            assertThat(answerTo("#{00010361} = append #{} [#{00} #{01} 3 #\"a\"]"))
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{00010361} = head insert #{} [#{00} #{01} 3 #\"a\"]"))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an integer in a block is one byte and must fit in one")
        void putsAnIntegerInAsOneByte() {
            assertThat(answerTo("#{00} = append #{} [0]"))
                    .as("nought is the floor")
                    .isEqualTo("#(true)");
            assertThat(answerTo("#{FF} = append #{} [255]"))
                    .as("and 255 is the ceiling")
                    .isEqualTo("#(true)");
            assertThat(readTheErrorIdOf("append #{} [300]")).isNotEqualTo("no-error");
            assertThat(readTheErrorIdOf("append #{} [256]")).isNotEqualTo("no-error");
            assertThat(readTheErrorIdOf("append #{} [-1]")).isNotEqualTo("no-error");
            assertThat(readTheErrorIdOf("insert #{} [300]")).isNotEqualTo("no-error");
        }

        @Test
        @DisplayName("text in a block is UTF-8 like text anywhere else")
        void textInABlock() {
            assertThat(answerTo("#{616263} = append #{} [\"abc\"]")).isEqualTo("#(true)");
            assertThat(answerTo("#{E28690} = append #{} [\"^(2190)\"]")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("an empty block adds nothing")
        void addsNothingForAnEmptyBlock() {
            assertThat(answerTo("#{00} = append #{00} []")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("anything else in the block is refused")
        void refusesAnythingElse() {
            assertThat(readTheErrorIdOf("append #{} [none]")).isNotEqualTo("no-error");
            assertThat(readTheErrorIdOf("append #{} [1.5]")).isNotEqualTo("no-error");
            assertThat(readTheErrorIdOf("append #{} [[1]]")).isNotEqualTo("no-error");
        }

        @Test
        @DisplayName("a tuple or a ref among them, though either goes in by itself")
        void refusesATupleOrARefAmongOthers() {
            for (String modify : List.of("append", "insert", "change")) {
                assertThat(readTheErrorIdOf(modify + " #{01} [1 1.2.3]")).isEqualTo("invalid-arg");
                assertThat(readTheErrorIdOf(modify + " #{01} [1 @abc]")).isEqualTo("invalid-arg");
            }
            assertThat(answerTo("#{01616263} = append #{01} @abc")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("the whole block is joined before /PART counts its bytes, so a later value is refused too")
        void joinsAllBeforePartCounts() {
            assertThat(readTheErrorIdOf("append/part #{} [1 1.2.3] 1")).isEqualTo("invalid-arg");
            assertThat(answerTo("#{01} = append/part #{} [1 2] 1")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("PARSE's INSERT refuses the same")
        void parseRefusesTheSame() {
            assertThat(readTheErrorIdOf("parse #{01} [insert ([1.2.3])]")).isEqualTo("invalid-arg");
            assertThat(answerTo("b: #{01} parse b [insert (1.2.3)] b = #{01020301}")).isEqualTo("#(true)");
        }
    }

    @Nested
    @DisplayName("the other kinds of block")
    class FromOtherKindsOfBlock {

        @Test
        @DisplayName("a paren, a path and a hash are refused whole")
        void refusesEveryKindButABlock() {
            for (String several : List.of("quote (1 2)", "as path! [1 2]", "make hash! [1 2]", "quote a/b")) {
                assertThat(answerTo("v: " + several + " e: try [append #{} :v] reduce [e/id same? v e/arg1]"))
                        .as(several).isEqualTo("[invalid-arg #(true)]");
            }
        }

        @Test
        @DisplayName("by PARSE's INSERT as well")
        void parseRefusesAParen() {
            assertThat(readTheErrorIdOf("parse #{01} [insert (quote (1))]")).isEqualTo("invalid-arg");
        }
    }

    @Nested
    @DisplayName("other values into a binary")
    class FromOtherValues {

        @Test
        @DisplayName("a bare integer is one byte")
        void putsABareIntegerInAsOneByte() {
            assertThat(answerTo("#{0003} = append #{00} 3")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a tuple gives the octets it keeps")
        void putsATupleInAsItsOctets() {
            assertThat(answerTo("#{010203} = append #{} 1.2.3")).isEqualTo("#(true)");
        }
    }
}
