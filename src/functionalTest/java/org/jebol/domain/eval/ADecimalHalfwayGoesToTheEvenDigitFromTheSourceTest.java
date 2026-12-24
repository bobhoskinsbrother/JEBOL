package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADecimalHalfwayGoesToTheEvenDigitFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a number halfway between two of its last digit goes to the even one")
    @CsvSource(delimiter = '|', textBlock = """
            mold 100000000000000.5                                     | "100000000000000.0"
            mold 100000000000001.5                                     | "100000000000002.0"
            mold -100000000000000.5                                    | "-100000000000000.0"
            mold 12345678901234.25                                     | "12345678901234.2"
            mold 12345678901234.75                                     | "12345678901234.8"
            mold 1000000.5x1                                           | "1000000x1"
            mold 1000001.5x1                                           | "1000002x1"
            to percent! 1000000000000.5                                | 100000000000050%
            form 100000000000000.5                                     | "100000000000000.0"
            to string! 100000000000001.5                               | "100000000000002.0"
            mold/all 611140233449528.625                               | "611140233449528.62"
            mold/all 747868410738954.625                               | "747868410738954.62"
            mold/all to percent! 611140233449528.625                   | "61114023344952862%"
            to decimal! #{4305417577AFC855}                            | 747868410738954.62
            mold/all 0.1                                               | "0.10000000000000001"
            mold/all 12345678.5x1                                      | "12345678x1"
            """)
    void writesTheEvenDigit(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a percent is rounded as a decimal is, with every digit and its sign")
    @CsvSource(delimiter = '|', textBlock = """
            mold/all round 12.345%                                     | "12%"
            mold/all round -0.5%                                       | "-1%"
            mold/all round -0.3%                                       | "-0%"
            mold/all round/floor -0.0%                                 | "-0%"
            mold/all round/to -7.5e-7 1%                               | "-0%"
            mold/all round/to 100000000000000.5% 0.25%                 | "100000000000000.5%"
            mold/all round/to -270439422870917.88% 0.1%                | "-270439422870917.92%"
            mold/all round/to/ceiling 100000000000000.5% 33%           | "100000000000032.01%"
            mold/all round/to 14.75% 0.1%                              | "14.799999999999999%"
            mold/all round/to 0.1 3%                                   | "8.9999999999999997%"
            mold/all round/to 0.7% 0.1                                 | "0%"
            mold/all round/to 1.1 1%                                   | "110.00000000000001%"
            """)
    void keepsEveryDigitOfAPercent(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
