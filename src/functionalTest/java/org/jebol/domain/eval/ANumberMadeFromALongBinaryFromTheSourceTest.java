package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ANumberMadeFromALongBinaryFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a number is made from the first eight bytes, whatever follows them")
    @CsvSource(delimiter = '|', textBlock = """
            to integer! #{01}                              | 1
            to integer! #{01020304050607}                  | 283686952306183
            to integer! #{0102030405060708}                | 72623859790382856
            to integer! #{010203040506070809}              | 72623859790382856
            to integer! next #{000102030405060708090A}     | 72623859790382856
            to integer! #{0F0000000000000000000000}        | 1080863910568919040
            to integer! #{00000000000000000000000F}        | 0
            to integer! #{FFFFFFFFFFFFFFFFFF}              | -1
            make integer! #{010203040506070809}            | 72623859790382856
            to-integer #{010203040506070809}               | 72623859790382856
            to decimal! #{3FF000000000000001}              | 1.0
            to decimal! next #{003FF00000000000000001}     | 1.0
            """)
    void readsTheFirstEightBytes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("degrees and radians are multiplied before they are divided")
    @CsvSource(delimiter = '|', textBlock = """
            mold/all to-radians to-radians 180   | "0.054831135561607541"
            mold/all to-radians 1e10             | "174532925.19943294"
            to-radians 180                       | 3.14159265358979
            to-degrees 3.141592653589793         | 180.0
            """)
    void multipliesFirst(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
