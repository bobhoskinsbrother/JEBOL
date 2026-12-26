package dev.jebol.optional.bases;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class Base36AndBase85FromTheSourceTest {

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
    @DisplayName("base 36 is a codec for one sixty-four bit number")
    class BaseThirtySix {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "'#{}',                     ''",
                "'#{00}',                   '0'",
                "'#{0000}',                 '0'",
                "'#{FF}',                   '73'",
                "'#{FFFFFFFFFFFFFF}',       'JPIA9PM8JR3'",
                "'#{FFFFFFFFFFFFFFFF}',     '3W5E11264SGSF'",
        })
        @DisplayName("ENBASE writes the fewest digits that carry it")
        void enbaseWritesTheFewestDigits(String given, String expected) {
            assertThat(answerTo("enbase " + given + " 36"))
                    .isEqualTo('"' + expected + '"');
        }

        @Test
        @DisplayName("and refuses more than eight bytes, there being no such number")
        void refusesMoreThanEightBytes() {
            assertThat(readTheErrorIdFrom("enbase " + makeBytesOfLength(9) + " 36"))
                    .isEqualTo("out-of-range");
            assertThat(readTheErrorIdFrom("enbase " + makeBytesOfLength(8) + " 36"))
                    .isEqualTo("no-error");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "'\"\"',              '#{}'",
                "'\"0\"',             '#{0000000000000000}'",
                "'\"1\"',             '#{0000000000000001}'",
                "'\"Z\"',             '#{0000000000000023}'",
                "'\"z\"',             '#{0000000000000023}'",
                "'\"1Z\"',            '#{0000000000000047}'",
                "'\"ZZZZZZZZZZZZ\"',  '#{41C21CB8E0FFFFFF}'",
                "'\"ZZZZZZZZZZZZZ\"', '#{3F4C09FFA3FFFFFF}'",
        })
        @DisplayName("DEBASE answers eight bytes whatever the digits were")
        void debaseAnswersEightBytes(String given, String expected) {
            assertThat(answerTo("mold debase " + given + " 36"))
                    .isEqualTo('"' + expected + '"');
        }

        @Test
        @DisplayName("and reads thirteen digits at most, and only alphanumeric ones")
        void readsAtMostThirteenDigitsFromTheAlphabet() {
            assertThat(readTheErrorIdFrom("debase \"ZZZZZZZZZZZZZZ\" 36"))
                    .isEqualTo("invalid-data");
            assertThat(readTheErrorIdFrom("debase \"!!\" 36")).isEqualTo("invalid-data");
            assertThat(readTheErrorIdFrom("debase \"ZZZZZZZZZZZZZ\" 36")).isEqualTo("no-error");
        }

        @Test
        @DisplayName("so the two are not inverses, which is the point of the shape")
        void failsToRoundTrip() {
            assertThat(answerTo("mold debase enbase #{01} 36 36"))
                    .isEqualTo("\"#{0000000000000001}\"");
        }
    }

    @Nested
    @DisplayName("base 85 is Ascii85")
    class BaseEightyFive {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "'\"\"',             ''",
                "'\"h\"',            'BE'",
                "'\"he\"',           'BOq'",
                "'\"hel\"',          'BOtu'",
                "'\"hell\"',         'BOu!r'",
                "'\"hello\"',        'BOu!rDZ'",
                "'\"hello world!\"', 'BOu!rD]j7BEbo80'",
        })
        @DisplayName("four bytes become five characters, and a short group one more")
        void writesFourBytesAsFiveCharacters(String given, String expected) {
            assertThat(answerTo("enbase " + given + " 85"))
                    .isEqualTo('"' + expected + '"');
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "'#{00}',                 '!!'",
                "'#{0000}',               '!!!'",
                "'#{000000}',             '!!!!'",
                "'#{00000000}',           'z'",
                "'#{0000000000000000}',   'zz'",
                "'#{000000000000000000}', 'zz!!'",
                "'#{FF00000000}',         'rr<$!!!'",
                "'#{FFD8FFE0}',           's4IA0'",
                "'#{FFFFFFFF}',           's8W-!'",
        })
        @DisplayName("and a whole zero group is the letter z, a partial one is not")
        void writesAWholeZeroGroupAsZed(String given, String expected) {
            assertThat(answerTo("enbase " + given + " 85"))
                    .isEqualTo('"' + expected + '"');
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"B E", "B^-E", "B^/E", "B^ME"})
        @DisplayName("whitespace between characters is skipped when reading")
        void whitespaceIsSkippedWhenReading(String spaced) {
            assertThat(answerTo("mold debase {" + spaced + "} 85"))
                    .isEqualTo("\"#{68}\"");
        }

        @Test
        @DisplayName("a last digit on its own adds no byte, and one too large for a group is refused")
        void readsALastDigitOnItsOwn() {
            assertThat(answerTo("debase {f} 85")).isEqualTo("#{}");
            assertThat(answerTo("debase {s8W-!f} 85")).isEqualTo("#{FFFFFFFF}");
            assertThat(answerTo("debase/part {abcdefg} 85 6")).isEqualTo("#{C989A3A2}");
            assertThat(readTheErrorIdFrom("debase {s8W-!u} 85")).isEqualTo("invalid-data");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"'!!$!', '#{000055}'", "'!!*#', '#{0000FF}'", "'5sdq', '#{414243}'", "'!!$! ', '#{000055}'"})
        @DisplayName("a short group is filled up as R3 fills it")
        void fillsAShortGroup(String given, String expected) {
            assertThat(answerTo("debase {" + given + "} 85")).isEqualTo(expected);
        }

        @ParameterizedTest(name = "[{0}]")
        @ValueSource(strings = {"s8W-! ", " ", "z ", "z z"})
        @DisplayName("white space begins a group, so nothing or a z after it is refused")
        void refusesAGroupOfWhiteSpace(String given) {
            assertThat(readTheErrorIdFrom("debase {" + given + "} 85")).isEqualTo("invalid-data");
        }

        @Test
        @DisplayName("and what it will not read is refused rather than guessed at")
        void refusesWhatItWillNotRead() {
            assertThat(readTheErrorIdFrom("debase \"abcx\" 85")).isEqualTo("invalid-data");
            assertThat(readTheErrorIdFrom("debase \"~>\" 85")).isEqualTo("invalid-data");
            assertThat(readTheErrorIdFrom("debase {s8W-\"} 85")).isEqualTo("invalid-data");
            assertThat(readTheErrorIdFrom("debase \"u\" 85")).isEqualTo("invalid-data");
        }

        @Test
        @DisplayName("and the round trip holds, because a short group records its length")
        void roundTrips() {
            assertThat(answerTo("""
                    every-one: true
                    foreach n [0 1 2 3 4 5 6 7 8 9 16 17] [
                        b: copy #{}
                        repeat i n [append b (i * 37) // 256]
                        unless b = debase enbase b 85 85 [every-one: false]
                    ]
                    every-one""")).isEqualTo("#(true)");
        }
    }

    @Test
    @DisplayName("ENBASE writes a whole number in either, and /FLAT and /URL change nothing")
    void writesAWholeNumber() {
        assertThat(answerTo("""
                equal? [{73} {!<N} {!<N}] reduce [
                    enbase 255 36 enbase/flat #{0102} 85 enbase/url #{0102} 85
                ]""")).isEqualTo("#(true)");
    }
}
