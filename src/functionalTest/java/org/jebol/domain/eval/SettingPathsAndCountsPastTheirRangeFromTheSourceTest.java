package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SettingPathsAndCountsPastTheirRangeFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    private static String errorFrom(String source) {
        return answerTo(String.format("""
                error: try [%s] reduce [error/id error/arg1 error/arg2]""", source));
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("SET writes through a path whatever the path reaches")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            x: [1 2 3] set 'x/2 9 x                         | [1 9 3]
            x: [a 1] set 'x/a 5 x                           | [a 5]
            x: "abc" set 'x/2 #"z" x                        | "azc"
            x: #{010203} set 'x/2 9 x                       | #{010903}
            x: 1.2.3 set 'x/2 9 x                           | 1.9.3
            x: 1x2 set 'x/x 9 x                             | 9x2
            x: 1-1-2000 set 'x/year 2001 x                  | 1-Jan-2001
            x: #[a 1] set 'x/b 5 x/b                        | 5
            x: [1 [2 3]] set 'x/2/1 9 x                     | [1 [9 3]]
            x: [1 2 3] n: 2 set 'x/:n 9 x                   | [1 9 3]
            x: [1 2 3] n: 0 set 'x/(n: n + 1) 9 reduce [n x] | [1 [9 2 3]]
            x: object [a: object [b: 1]] set 'x/a/b 5 x/a/b | 5
            x: [1 2 3] set 'x/1 [5 6]                       | [5 6]
            """)
    void writeThroughPath(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("SET/ANY writes unset through a path, and plain SET refuses it")
    void writeUnsetOnlyWithAny() {
        assertThat(answerTo("x: object [a: 1] set/any 'x/a () unset? get/any 'x/a")).isEqualTo("#(true)");
        assertThat(errorFrom("x: object [a: 1] set 'x/a ()")).startsWith("[need-value");
    }

    @Test
    @DisplayName("SET through a path is refused where an assignment is")
    void refuseWhatAssignmentRefuses() {
        assertThat(errorFrom("x: protect [1 2 3] set 'x/1 9")).startsWith("[protected");
        assertThat(errorFrom("x: object [a: 1] protect 'x/a set 'x/a 9")).startsWith("[locked-word");
        assertThat(errorFrom("x: 5 set 'x/a 1")).isEqualTo("[bad-path-type x/a #(integer!)]");
        assertThat(errorFrom("x: 1 set to path! [x] 5")).startsWith("[cannot-use");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("an empty path is refused naming the end")
    @CsvSource(textBlock = """
            get to path! []
            do reduce [to path! []]
            do reduce [to set-path! [] 5]
            """)
    void refuseEmptyPath(String source) {
        assertThat(errorFrom(source)).startsWith("[bad-path-type").endsWith("#(end!)]");
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("LCM keeps the sign, and SHIFT by the smallest number shifts everything out")
    @CsvSource(delimiter = '|', textBlock = """
            lcm 4 6                                | 12
            lcm 4 -6                               | -12
            lcm -4 6                               | -12
            lcm -4 -6                              | 12
            lcm 0 5                                | 0
            lcm 65536 65537                        | 4295032832
            shift 1 -9223372036854775808           | 0
            shift -1 -9223372036854775808          | -1
            shift/logical -1 -9223372036854775808  | 0
            shift/logical -1 -63                   | 1
            """)
    void keepSignAndRange(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("LCM past sixty-four bits is an overflow")
    void refuseProductPastSixtyFourBits() {
        assertThat(errorFrom("lcm 9223372036854775807 2")).startsWith("[overflow");
    }

    @ParameterizedTest(name = "{0} | names {1}")
    @DisplayName("a day or a tuple's part past thirty-two bits is out of range")
    @CsvSource(delimiter = '|', textBlock = """
            1-1-2000 + 2147483648        | 2147483648
            1-1-2000 - 2147483648        | 2147483648
            1-1-2000 - -2147483649       | -2147483649
            to tuple! [1 2147483648]     | 2147483648
            """)
    void refuseNumbersPastThirtyTwoBits(String source, String named) {
        assertThat(errorFrom(source)).isEqualTo("[out-of-range " + named + " _]");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("a repeat longer than any series is refused at once")
    @CsvSource(textBlock = """
            insert/dup copy [] [1 2] 1073741824
            append/dup copy #{} #{0102} 1073741824
            append/dup copy {} {ab} 1073741824
            change/dup copy [1] [1 2] 1073741824
            """)
    void refuseRepeatLongerThanAnySeries(String source) {
        assertThat(errorFrom(source)).startsWith("[past-end");
    }

    @Test
    @DisplayName("nothing repeated any number of times is nothing")
    void repeatNothing() {
        assertThat(answerTo("insert/dup [] [] 2147483647")).isEqualTo("[]");
        assertThat(answerTo("append/dup copy {a} {} 2147483647")).isEqualTo("""
                "a"
                """.strip());
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("TAKE of a vector ignores /all, and /last counts from its own end")
    @CsvSource(delimiter = '|', textBlock = """
            v: make vector! [1 2 3] reduce [take/all v length? v]           | [1 2]
            v: make vector! [1 2 3] reduce [take/all/last v length? v]      | [3 2]
            v: make vector! [1 2 3] reduce [take/last tail v length? v]     | [3 2]
            v: make vector! [1 2 3] reduce [take tail v length? v]          | [_ 3]
            v: make vector! [1 2 3] reduce [length? take/part/all v 2 length? v] | [2 1]
            v: make vector! [1 2 3] reduce [first take/part tail v -1 length? v] | [3 2]
            """)
    void takeFromVector(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a carriage return on its own ends a line")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            deline/lines {a^Mb}          | ["a" "b"]
            deline/lines {a^M^/b^Mc^/d}  | ["a" "b" "c" "d"]
            deline/lines {a^M^M^/b}      | ["a" "" "b"]
            deline/lines {a^M}           | ["a"]
            deline/lines {}              | []
            deline/lines next {a^/b^/c}  | ["" "b" "c"]
            """)
    void endLineAtCarriageReturn(String source, String expected) {
        assertThat(answerTo(expected + " = " + source)).isEqualTo("#(true)");
    }
}
