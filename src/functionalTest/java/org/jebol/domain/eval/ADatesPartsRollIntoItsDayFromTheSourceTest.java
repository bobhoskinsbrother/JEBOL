package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADatesPartsRollIntoItsDayFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("what is written to a part past its end rolls into the rest of the date")
    @CsvSource(delimiter = '|', textBlock = """
            d: 1-Jan-2020/5:00 d/time: 25:00 d                         | 2020-01-02T01:00:00
            d: 1-Jan-2020/5:00 d/time: -1:00 d                         | 2019-12-31T23:00:00
            d: 1-Jan-2020/5:00 d/time: 100000 d                        | 2020-01-02T03:46:40
            d: 1-Jan-2020/5:00 d/time: -0.5 d                          | 2019-12-31T23:59:59.500000001
            d: 1-Jan-2020/5:00 d/hour: 30 d                            | 2020-01-02T06:00:00
            d: 1-Jan-2020/5:00 d/minute: 1500 d                        | 2020-01-02T06:00:00
            d: 1-Jan-2020/5:00:59 d/second: 90000 d                    | 2020-01-02T06:00:00
            d: 1-Jan-2020/5:06:07.5 d/second: 7.25 d                   | 2020-01-01T05:06:07.25
            d: 1-Jan-2020/5:00 d/second: none d                        | 2020-01-01T05:00:00
            d: 1-Jan-2020 d/hour: 30 d                                 | 2020-01-02T06:00:00
            d: 31-Dec-2020 d/day: 32 d                                 | 2021-01-01
            d: 1-Jan-2020 d/day: 0 d                                   | 2019-12-31
            d: 1-Jan-2020 d/month: 25 d                                | 2022-01-01
            d: 1-Jan-2020 d/month: 0 d                                 | 2019-12-01
            d: 31-Jan-2020 d/month: 2 d                                | 2020-03-02
            d: 29-Feb-2020 d/year: 2021 d                              | 2021-03-01
            d: 1-Jan-2020 d/yearday: 367 d                             | 2021-01-01
            d: 1-Jan-2020 d/yearday: -1 d                              | 2019-12-30
            d: 1-Jan-2020/5:00+3:00 d/timezone: -8 d                   | 2019-12-31T18:00:00-08:00
            d: 1-Jan-2020/5:00+3:00 d/timezone: none d                 | 2020-01-01T02:00:00
            d: 1-Jan-2020/5:00+3:00 d/zone: none d                     | 2020-01-01T05:00:00
            d: 1-Jan-2020/5:00+3:00 d/zone: 1:20 d                     | 2020-01-01T05:00:00+01:15
            d: 1-Jan-2020/5:00+3:00 d/zone: 0:10 d                     | 2020-01-01T05:00:00
            d: 1-Jan-2020/5:00+3:00 d/zone: 2.9 d                      | 2020-01-01T05:00:00+02:00
            d: 1-Jan-2020 d/zone: 2 d                                  | 2020-01-01T00:00:00+02:00
            d: 1-Jan-2020/5:00+3:00 d/time: none d                     | 2020-01-01
            d: 1-Jan-2020/5:00+3:00 d/time: 1-Jan-2000/1:00+2:00 d     | 2020-01-01T23:00:00+03:00
            d: 1-Jan-2020/5:00 d/time: 1-Jan-2000 d                    | 2020-01-01
            d: 1-Jan-2020/5:00+3:00 d/time: 1-Jan-2000 d               | 2020-01-01T00:00:00
            d: 1-Jan-2020/5:00+3:00 d/date: 5-May-2021 d               | 2021-05-05T05:00:00
            d: 1-Jan-2020/5:00 d/date: 5-May-2021/10:00+3:00 d         | 2021-05-05T05:00:00+03:00
            d: 1-Jan-2020/5:00 d/date: 5-May-2021/1:00+3:00 d          | 2021-05-04T05:00:00+03:00
            d: 1-Jan-2020 d/date: 5-May-2021/10:00+3:00 d              | 2021-05-05T00:00:00
            d: 1-Jan-2020/5:00+3:00 d/utc: 5-May-2021/1:00+3:00 d      | 2021-05-04T22:00:00
            d: 1-Jan-2020 d/julian: 1721059.5 d                        | 0000-01-01T00:00:00
            d: 1-Jan-2020 d/julian: 2458850.75 d                       | 2020-01-02T06:00:00
            """)
    void rollsIntoDate(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a part refuses what no date can hold, and names the part as written")
    @CsvSource(delimiter = '|', textBlock = """
            d: 1-Jan-2020/5:00 d/second: -1                            | [out-of-range -1]
            d: 1-Jan-2020/5:00 d/hour: -1                              | [out-of-range -1]
            d: 1-Jan-2020/5:00 d/day: -1                               | [out-of-range -1]
            d: 1-Jan-2020/5:00 d/year: -1                              | [out-of-range -1]
            d: 1-Jan-2020/5:00 d/time: -1                              | [out-of-range -1]
            d: 1-Jan-2020/5:00 d/date: -5                              | [out-of-range -5]
            d: 1-Jan-2020/5:00 d/weekday: -1                           | [out-of-range -1]
            d: 1-Jan-2020/5:00 d/hour: 3000000000                      | [out-of-range 3000000000]
            d: 1-Jan-2020/5:00 d/hour: 1e10                            | [out-of-range 10000000000.0]
            d: 1-Jan-2020/5:00 d/julian: 1e10                          | [out-of-range 10000000000.0]
            d: 1-Jan-2020/5:00 d/julian: -5.0                          | [out-of-range -5.0]
            d: 1-Jan-2020/5:00 d/yearday: 1e10                         | [out-of-range 10000000000.0]
            d: 1-Jan-2020/5:00 d/zone: 16                              | [out-of-range zone]
            d: 1-Jan-2020/5:00 d/zone: 15:15                           | [out-of-range zone]
            d: 1-Jan-2020/5:00 x: 'zone d/:x: 16                       | [out-of-range :x]
            d: 1-Jan-2020/5:00 d/year: 20000                           | [type-limit #(date!)]
            d: 31-Dec-16383 d/day: 32                                  | [type-limit #(date!)]
            d: 1-Jan-0000 d/day: 0                                     | [type-limit #(date!)]
            d: 1-Jan-2020 d/month: 2000000000                          | [type-limit #(date!)]
            d: 1-Jan-2020 d/yearday: -800000                           | [type-limit #(date!)]
            d: 31-Dec-16383/23:00 d/zone: -5                           | [type-limit #(date!)]
            d: 1-Jan-0000/1:00 d/zone: 5                               | [type-limit #(date!)]
            d: 1-Jan-2020/5:00 d/yearday: 5.5                          | [bad-field-set yearday]
            d: 1-Jan-2020/5:00 d/yearday: none                         | [bad-field-set yearday]
            d: 1-Jan-2020/5:00 d/julian: 5                             | [bad-field-set julian]
            d: 1-Jan-2020/5:00 d/weekday: "a"                          | [bad-field-set weekday]
            d: 1-Jan-2020/5:00 d/time: 5%                              | [bad-field-set time]
            d: 1-Jan-2020/5:00 d/year: 5%                              | [bad-field-set year]
            d: 1-Jan-2020/5:00 d/date: 1:00                            | [bad-field-set date]
            d: 1-Jan-2020/5:00 d/utc: none                             | [bad-field-set utc]
            d: 1-Jan-2020/5:00 x: 'hour d/:x: "a"                      | [bad-field-set :x]
            d: 1-Jan-2020/5:00 d/13: 5                                 | [bad-field-set 13]
            d: 1-Jan-2020/5:00 d/weekday: 5                            | [bad-path-set d/weekday:]
            d: 1-Jan-2020/5:00 d/weekday: none                         | [bad-path-set d/weekday:]
            d: 1-Jan-2020/5:00 d/foo: 5                                | [invalid-path d/foo:]
            d: 1-Jan-2020/5:00 d/15: 5                                 | [invalid-path d/15:]
            d: 1-Jan-2020/5:00 d/(first ['zone]): 5                    | [invalid-path d/(first ['zone]):]
            d: 1-Jan-2020/5:00 d/time/hour: 7                          | [invalid-path d/time/hour:]
            d: 1-Jan-2020/5:00 d/zone/1: 7                             | [invalid-path d/zone/1:]
            """)
    void refusesPart(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
