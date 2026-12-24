package org.jebol.domain.read;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AZeroEndsTheSourceFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("what comes after a zero is not looked at, text or not")
    @CsvSource(delimiter = '|', textBlock = """
            transcode #{0080}                                  | []
            transcode #{610080}                                | [a]
            transcode #{6120006280}                            | [a]
            transcode #{3C613E0080}                            | [<a>]
            transcode/one #{610080}                            | a
            transcode/part #{610080} 3                         | [a]
            load/all #{610080}                                 | [a]
            transcode to-string #{610062}                      | [a]
            r: transcode/error #{610080} index? second r       | 2
            r: transcode/next #{610062} index? second r        | 2
            """)
    void stopsAtTheZero(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("DO and MAKE BLOCK! of a binary stop at the zero too")
    @CsvSource(delimiter = '|', textBlock = """
            do #{0080}                                         | #(unset)
            do #{310080}                                       | 1
            do #{3120320080}                                   | 2
            make block! #{610080}                              | [a]
            make paren! #{610080}                              | (a)
            """)
    void doStopsAtTheZero(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("what is still open at the zero never closes")
    @CsvSource(delimiter = '|', textBlock = """
            transcode #{220080}       | [invalid "string"]
            transcode #{7B007D80}     | [invalid "string"]
            transcode #{5B005D80}     | [missing "end-of-script"]
            """)
    void refusesWhatIsOpen(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused")
    @DisplayName("bytes before the zero must be text")
    @CsvSource({"transcode #{8000}", "transcode #{80}", "transcode #{61208000}"})
    void refusesBytesBeforeTheZero(String source) {
        assertThat(answerTo("e: try [" + source + "] e/id")).isEqualTo("invalid-chars");
    }

    @ParameterizedTest(name = "{0} names {1}")
    @DisplayName("the error /ERROR gives for an empty source names it and where the call stood")
    @CsvSource(delimiter = '|', textBlock = """
            transcode/one/error #{}         | [past-end #{} transcode]
            transcode/error #{0080}         | [past-end #{0080} transcode]
            transcode/next/error { }        | [past-end " " transcode]
            transcode/only/error {;a}       | [past-end ";a" transcode]
            """)
    void namesTheEmptySource(String source, String expected) {
        assertThat(answerTo("e: " + source + " reduce [e/id e/arg1 first e/where]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} names nothing")
    @DisplayName("the error raised without /ERROR names nothing")
    @CsvSource({"transcode/one #{}", "transcode/next { }"})
    void namesNothingWhenRaised(String source) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo("[past-end _]");
    }
}
