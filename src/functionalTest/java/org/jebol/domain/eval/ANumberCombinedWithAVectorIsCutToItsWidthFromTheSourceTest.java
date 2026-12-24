package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ANumberCombinedWithAVectorIsCutToItsWidthFromTheSourceTest {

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
    @DisplayName("a number is made one of the vector's own before it is combined")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            v: #(int64! [1]) + 9007199254740993 | #(int64! [9007199254740994])
            v: #(int64! [3]) * 9007199254740993 | #(int64! [27021597764222979])
            v: #(int64! [9007199254740993]) / 1 | #(int64! [9007199254740993])
            v: #(uint8! [10]) + 257             | #(uint8! [11])
            v: #(uint8! [10]) - 1.9             | #(uint8! [9])
            v: #(int8! [100]) + 100             | #(int8! [-56])
            v: #(int64! [1]) * 1e30             | #(int64! [-9223372036854775808])
            """)
    void cutNumber(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("unsigned numbers are divided unsigned, and 0 divides nothing")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            v: #(uint64! [-1]) / 2                   | #(uint64! [9223372036854775807])
            v: #(uint64! [-1]) % 10                  | #(uint64! [5])
            v: #(uint32! [-1]) / 2                   | #(uint32! [2147483647])
            v: #(uint16! [-1]) % #(uint16! [7])      | #(uint16! [1])
            v: #(uint64! [-1 5]) / #(uint64! [2 -1]) | #(uint64! [9223372036854775807 0])
            v: #(int8! [-128]) / -1                  | #(int8! [-128])
            v: #(float32! [1.5]) + 1                 | #(float32! [2.5])
            v: #(uint8! [10]) / 0                    | [zero-divide _]
            """)
    void divideUnsigned(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
