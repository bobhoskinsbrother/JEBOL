package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADateMovesByWhatAClockCanHoldFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a decimal moves a date by days and their parts")
    @CsvSource(delimiter = '|', textBlock = """
            20-Sep-2021 + 1.5                        | 2021-09-21T12:00:00
            20-Sep-2021 - 1.5                        | 2021-09-18T12:00:00
            20-Sep-2021/12:00 + 0.25                 | 2021-09-20T18:00:00
            20-Sep-2021/12:00 + 100000.0             | 2295-07-06T12:00:00
            """)
    void movesByDays(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused")
    @DisplayName("one past what a clock can count is type-limit, and never another date")
    @CsvSource(delimiter = '|', textBlock = """
            20-Sep-2021 + 1632142001.0
            20-Sep-2021/12:46:41 + 1632142001.0
            20-Sep-2021/12:46:41 - 1632142001.0
            20-Sep-2021 + 1e300
            """)
    void refusesWhatNoClockHolds(String source) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo("[type-limit #(date!)]");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a Julian day adds its hours, minutes and seconds before the day")
    @CsvSource(delimiter = '|', textBlock = """
            pick 1-Jan-2020/10:11:12+2:00 14         | 2458849.841111111
            pick 1-Jan-2020 14                       | 2458850.0
            """)
    void countsJulianDays(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
