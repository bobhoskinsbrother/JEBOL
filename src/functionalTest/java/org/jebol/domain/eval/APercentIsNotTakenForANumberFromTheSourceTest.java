package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class APercentIsNotTakenForANumberFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a gob's size, a time's field and a vector's arithmetic refuse a percent, and a character has no field to set")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [] g/size: 50%                                | [bad-path-set g/size:]
            g: make gob! [] g/offset: 50%                              | [bad-path-set g/offset:]
            make gob! [size: 50%]                                      | [bad-field-set size:]
            t: 1:02:03 t/hour: 50%                                     | [bad-path-set t/hour:]
            t: 1:02:03 t/second: 50%                                   | [bad-path-set t/second:]
            t: 1:02:03 t/3: 50%                                        | [bad-path-set t/3:]
            t: 1:02:03 t/4: 50%                                        | [bad-path-set t/4:]
            (make vector! [int8! [7 -8]]) + 50%                        | [cannot-use add:]
            50% + make vector! [int8! [7 -8]]                          | [cannot-use add:]
            (make vector! [float! [7 -8]]) * 50%                       | [cannot-use multiply:]
            50% * make vector! [double! [7 -8]]                        | [cannot-use multiply:]
            (make vector! [int8! [7 -8]]) / 50%                        | [cannot-use divide:]
            (make vector! [int8! [7 -8]]) % 50%                        | [cannot-use remainder:]
            (make vector! [int8! [7 -8]]) and 50%                      | [expect-arg and]
            #"a" + 1 c: #"a" c/foo: 5                                  | [bad-path-set c/foo:]
            c: #"a" c/1: 5                                             | [bad-path-set c/1:]
            """)
    void refusesPercent(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("they take a decimal")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [] g/size: 1.5 g/size                         | 1.5x1.5
            t: 1:02:03 t/second: 1.5 t                                 | 1:02:01.5
            t: 1:02:03 t/hour: 2.9 t                                   | 2:02:03
            (make vector! [int8! [7 -8]]) + 1.9                        | #(int8! [8 -7])
            (make vector! [float! [7 -8]]) * 0.5                       | #(float32! [3.5 -4.0])
            """)
    void takesDecimals(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
