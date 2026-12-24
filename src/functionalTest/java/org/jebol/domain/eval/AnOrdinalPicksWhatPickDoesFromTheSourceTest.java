package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnOrdinalPicksWhatPickDoesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("FIRST to TENTH pick from dates, times, maps and bitsets as PICK does")
    @CsvSource(delimiter = '|', textBlock = """
            first 1-Jan-2020/10:11:12+2:00           | 2020
            second 1-Jan-2020/10:11:12+2:00          | 1
            fourth 1-Jan-2020/10:11:12+2:00          | 10:11:12
            fifth 1-Jan-2020/10:11:12+2:00           | 1-Jan-2020
            sixth 1-Jan-2020/10:11:12+2:00           | 2:00
            seventh 1-Jan-2020/10:11:12+2:00         | 10
            eighth 1-Jan-2020/10:11:12+2:00          | 11
            ninth 1-Jan-2020/10:11:12+2:00           | 12
            tenth 1-Jan-2020/10:11:12+2:00           | 3
            fourth 1-Jan-2020                        | _
            first 10:11:12                           | 10
            second 10:11:12                          | 11
            third 10:11:12.5                         | 12.5
            fourth 10:11:12                          | _
            second #[a 1 b 2]                        | _
            first charset "a"                        | #(false)
            first [a b]                              | a
            tenth [a b]                              | _
            first 1x2                                | 1.0
            second "abc"                             | #"b"
            """)
    void picksAsPickDoes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("an ordinal of a port asks its actor to PICK, and tells an actor written in REBOL no position")
    @CsvSource(delimiter = '|', textBlock = """
            actor: [pick: func [port n] [reduce ['picked n]]] | first p     | [picked _]
            actor: [pick: func [port n] [reduce ['picked n]]] | third p     | [picked _]
            actor: [pick: func [port n] [reduce ['picked n]]] | pick p 3    | [picked 3]
            actor: [length?: func [port] [5]]                 | first p     | [no-port-action pick:]
            """)
    void asksTheActor(String actor, String asked, String expected) {
        assertThat(answerTo("sys/make-scheme [name: 'picking " + actor + "] p: make port! picking:// "
                + "r: try [" + asked + "] either error? :r [reduce [r/id r/arg1]] [r]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "pick {0} {1} is {2}")
    @DisplayName("PICK of a port's queue takes true and false for the first and second place")
    @CsvSource(delimiter = '|', textBlock = """
            system/ports/event | true  | _
            system/ports/event | false | _
            [a b]              | true  | a
            [a b]              | false | b
            """)
    void takesALogic(String subject, String place, String expected) {
        assertThat(answerTo("pick " + subject + " " + place)).isEqualTo(expected);
    }
}
