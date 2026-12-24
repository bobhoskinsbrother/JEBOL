package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ASetPathWritesEverySegmentPastAPartFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("each segment past a part writes to the same value")
    @CsvSource(delimiter = '|', textBlock = """
            u: 1.2.3 u/1/2: 9 u                                        | 9.9.3
            u: 1.2.3 u/1/2/3: 9 u                                      | 9.9.9
            u: 1.2.3 try [u/1/foo: 9] u                                | 9.2.3
            u: 1.2.3 u/3/2: none u                                     | 1.0.0
            t: 5:10 t/hour/2: 7 t                                      | 7:07
            t: 5:10 t/hour/minute/second: 7 t                          | 7:07:07
            t: 5:10 t/hour/1: 7 t                                      | 7:10
            p: 1x2 p/x/y: 9 p                                          | 9x9
            p: 1x2 try [p/x/foo: 9] p                                  | 9x2
            s: "abc" s/1/2: #"x" s                                     | "xxc"
            s: "abc" s/1/0: #"x" s                                     | "xbc"
            s: "abc" try [s/1/9: #"x"] s                               | "xbc"
            v: next #(int8! [1 2 3]) v/1/2: 5 head v                   | #(int8! [1 5 5])
            x: next #{010203} x/1/2: 9 head x                          | #{010909}
            c: charset "" c/120/121: true c = charset "xy"             | #(true)
            u: a@b.c u/user/2: #"x" to string! u                       | "xxb.c"
            u: a@b.c u/user/host: "x" u                                | x@x
            g: make gob! [size: 5x5] g/size/x/y: 7 g/size              | 7x7
            b: reduce [5:10] b/1/hour/minute: 7 b                      | [7:07]
            b: [a 1.2.3] b/a/1/2: 9 b                                  | [a 9.9.3]
            m: make map! [a 1x2] m/a/x/y: 9 m/a                        | 9x9
            o: object [t: 5:10] o/t/hour/minute: 7 o/t                 | 7:07
            n: 0 u: 1.2.3 u/(n: n + 1)/(n: n + 1): 9 reduce [n u]      | [2 9.9.3]
            d: 1-Jan-2000/5:00 try [d/time/hour: 7] d                  | 2000-01-01T00:00:07
            d: 1-Jan-2000/5:00 try [d/date/year: 2001] d               | 2000-01-01T05:00:00
            b: [a 1.2.3] b/a/1: 9 b                                    | [a 9.2.3]
            b: [a 1x2] b/a/x: 9 b                                      | [a 9x2]
            b: [a 1.2.3 a 4.5.6] b/a/2: 9 b                            | [a 1.9.3 a 4.5.6]
            b: ["k" 5:10] b/("k")/hour: 9 b                            | ["k" 9:10]
            b: [a 1-Jan-2000] b/a/year: 2001 b                         | [a 2001-01-01]
            b: [a [b 1.2.3]] b/a/b/1: 9 b                              | [a [b 9.2.3]]
            b: [x a 1x2] c: next b c/a/x: 9 b                          | [x a 9x2]
            """)
    void writesEverySegment(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a segment that will not take the value is refused, and a date stops after its first")
    @CsvSource(delimiter = '|', textBlock = """
            d: 1-Jan-2000/5:00 d/time/hour: 7                          | [invalid-path d/time/hour:]
            d: 1-Jan-2000/5:00 d/date/year: 2001                       | [bad-field-set date]
            d: 1-Jan-2000/5:00 d/time/hour: "a"                        | [bad-field-set time]
            d: 1-Jan-2000/5:00 d/zone/hour: 99                         | [out-of-range zone]
            d: 1-Jan-2000/5:00 d/year/1: 20000                         | [type-limit #(date!)]
            d: 1-Jan-2000/5:00 d/weekday/1: 5                          | [bad-path-set d/weekday/1:]
            d: 1-Jan-2000/5:00 d/foo/month: 7                          | [invalid-path d/foo/month:]
            t: 5:10 t/hour/1: "a"                                      | [bad-path-set t/hour/1:]
            t: 5:10 t/hour/1: -5                                       | [out-of-range -5]
            t: 5:10 t/hour/foo: 5                                      | [invalid-path t/hour/foo:]
            u: 1.2.3 u/1/foo: 9                                        | [invalid-arg foo]
            u: 1.2.3 u/20/1: 9                                         | [invalid-path u/20/1:]
            u: http://a.b u/1/2: #"x"                                  | [bad-path-set u/1/2:]
            s: "abc" s/0/2: #"x"                                       | [invalid-path s/0/2:]
            s: "abc" s/9/1: #"x"                                       | [out-of-range 9]
            s: "abc" s/1/user: #"x"                                    | [bad-path-set s/1/user:]
            v: #(int8! [1 2]) v/1/1: "a"                               | [invalid-arg "a"]
            x: #{0102} x/1/1: 999                                      | [out-of-range 999]
            i: make image! 2x2 i/1/1/2: 9                              | [bad-path-set i/1/1/2:]
            """)
    void refusesSegment(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
