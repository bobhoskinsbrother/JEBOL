package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADateIsReadFromTheStartOfATextFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a date is read from the start of a string, and what follows it is left")
    @CsvSource(delimiter = '|', textBlock = """
            to date! "6.1.2020"                                        | 2020-01-06
            to date! "2020.1.6"                                        | 2020-01-06
            to date! "6-Jan-2020x"                                     | 2020-01-06
            to date! "6-Jan-2020]"                                     | 2020-01-06
            to date! "6-Jan-2020/5:00x"                                | 2020-01-06T05:00:00
            to date! "6-Jan-2020/5:00GMT"                              | 2020-01-06T05:00:00
            to date! "Mon,6-Jan-2020"                                  | 2020-01-06
            to date! ",6-Jan-2020"                                     | 2020-01-06
            to date! "6-Jan-2020/5:00 "                                | 2020-01-06T05:00:00
            to date! "2020-01-06T05:00:00Z"                            | 2020-01-06T05:00:00
            """)
    void readsStart(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what is no string or no date is refused")
    @CsvSource(delimiter = '|', textBlock = """
            to date! <6-Jan-2020>                                      | [bad-make-arg #(date!)]
            to date! %6-Jan-2020                                       | [bad-make-arg #(date!)]
            to date! "6 Jan 2020"                                      | [invalid-chars _]
            to date! "31-Feb-2020"                                     | [bad-make-arg #(date!)]
            to date! "31-Dec-16383/23:00-5:00"                         | [type-limit #(date!)]
            to date! "1-Jan-0000/1:00+5:00"                            | [type-limit #(date!)]
            make date! [31 12 16383 25:00]                             | [type-limit #(date!)]
            make date! [31 12 16383 23:00 -5:00]                       | [type-limit #(date!)]
            make date! [1 1 2020 5:00 15:15]                           | [out-of-range 15:15]
            to date! "Mon, 6-Jan-2020"                                 | [invalid-chars _]
            """)
    void refusesDate(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("zones, spans and random dates")
    @CsvSource(delimiter = '|', textBlock = """
            make date! [1 1 2020 5:00 1:20]                            | 2020-01-01T05:00:00+01:15
            make date! [1 1 2020 5:00 15:14]                           | 2020-01-01T05:00:00+15:00
            difference 1-Jan-2020 14-Dec-1951                          | 596520:00
            difference 1-Jan-2020/5:00 14-Dec-1951/1:00                | 596524:00
            random/seed 1 random 5-Jan-2020/23:00-5:00                 | 0835-09-06T10:21:41.694224669-05:00
            random/seed 1 random 31-Dec-2020/23:00-5:00                | 1794-09-06T10:21:41.694224669-05:00
            random/seed 3 random 1-Jan-2020/1:00+5:00                  | 1450-05-02T12:38:06.044126356+05:00
            random/seed 1 random 1-Jan-2020                            | 0835-09-06
            """)
    void countsDates(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what is too far apart, too early or too large is refused")
    @CsvSource(delimiter = '|', textBlock = """
            difference 1-Jan-2020 13-Dec-1951                          | [overflow _]
            difference 13-Dec-1951 1-Jan-2020                          | [overflow _]
            random 1-Jan-0000                                          | [cannot-use random:]
            random 1-Jan-0000/5:00                                     | [cannot-use random:]
            random 1-Jan-0001/1:00+5:00                                | [cannot-use random:]
            make decimal! [1 309]                                      | [overflow _]
            make decimal! [-1 400]                                     | [overflow _]
            make decimal! [1.#INF 1]                                   | [overflow _]
            make decimal! [1 1.#INF]                                   | [overflow _]
            make decimal! "1e400"                                      | [overflow _]
            to percent! "1e400%"                                       | [overflow _]
            """)
    void refusesTooLarge(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
