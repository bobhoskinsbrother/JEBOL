package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ACountPastThirtyTwoBitsIsRefusedByNameFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.form(AnInterpreter.create().run(String.format("""
                set/any 'result try [%s]
                either error? :result [
                    mold/all/flat reduce [result/id :result/arg1]
                ] [
                    mold/all/flat :result
                ]""", source)).value());
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a vector's length and width are counts of 32 bits, and its number type may be left out")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            make vector! 2147483648                      | [out-of-range 2147483648]
            make vector! [int64! 2147483648]             | [out-of-range 2147483648]
            make vector! [integer! 2147483648]           | [out-of-range 2147483648]
            make vector! [signed integer! 32 2147483648] | [out-of-range 2147483648]
            make vector! [unsigned 8 5]                  | #(uint8! [0 0 0 0 0])
            make vector! [signed 32 [1 2 3]]             | #(int32! [1 2 3])
            make vector! [unsigned 16]                   | #(uint16! [])
            make vector! [unsigned decimal! 64]          | [bad-make-arg #(vector!)]
            """)
    void sizeVector(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("the room asked for in an object or a map is a count of 32 bits, cut before it is judged")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            make object! 2147483648 | [out-of-range 2147483648]
            make object! 1e300      | [out-of-range 1.0000000000000001e300]
            make object! -1         | [out-of-range -1]
            make object! -0.5       | #(object! [])
            make map! 2147483648    | [out-of-range 2147483648]
            make map! -0.5          | #(map! [])
            make map! -1            | [out-of-range -1]
            """)
    void sizeObjectOrMap(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("a place for PARSE's TO and THRU is a count of 32 bits")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            parse "abc" [to 2147483648]         | [out-of-range 2147483648]
            parse "abc" [thru -2147483649]      | [out-of-range -2147483649]
            parse [a b] [to 9999999999 end]     | [out-of-range 9999999999]
            parse "abc" [to 2147483647]         | #(true)
            parse "abc" [to -2147483648 to end] | #(true)
            """)
    void seekPlace(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("AND, OR and XOR of a character work on 32 bits and name the code point that cannot exist")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            v: #"a" or -2           | [invalid-char 4294967295]
            v: #"a" xor -2          | [invalid-char 4294967199]
            v: #"a" or -11111111111 | [invalid-char 1773790841]
            v: #"a" or 55296        | [invalid-char 55393]
            v: #"a" or 1114112      | [invalid-char 1114209]
            v: #"a" and -1          | #"a"
            v: #"a" or 4294967296   | #"a"
            """)
    void combineBitsOfCharacter(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
