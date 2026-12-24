package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReduceIntoReadsAWordOrAPathFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a word or a path given to REDUCE/INTO goes in as what it holds")
    @CsvSource(delimiter = '|', textBlock = """
            a: 5 head reduce/into 'a [1 2]                                  | [5 1 2]
            a: 5 head reduce/into/only 'a [] []                             | [5]
            a: 5 head reduce/into/no-set 'a []                              | [5]
            o: make object! [a: 5] head reduce/into first [o/a] []          | [5]
            b: [1 2] head reduce/into first [b/(1 + 1)] []                  | [2]
            b: [1 2] head reduce/into first [b/5] []                        | [_]
            f: does [7] type? first head reduce/into 'f []                  | #(function!)
            unset? first head reduce/into 'zork []                          | #(true)
            """)
    void readsWhatIsHeld(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("every other kind of word and path goes in as it stands, and without /INTO so do these")
    @CsvSource(delimiter = '|', textBlock = """
            a: 5 head reduce/into first [:a] []                             | [:a]
            a: 5 head reduce/into first [a:] []                             | [a:]
            o: make object! [a: 5] head reduce/into first ['o/a] []         | ['o/a]
            head reduce/into "x" []                                         | ["x"]
            a: 5 reduce 'a                                                  | a
            """)
    void keepsTheRest(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a word that is bound to nothing and a path that leads nowhere are refused")
    @CsvSource(delimiter = '|', textBlock = """
            reduce/into unbind 'a []                                        | not-defined
            a: _ reduce/into first [a/b] []                                 | bad-path-type
            """)
    void refusesWhatHoldsNothing(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] e/id")).isEqualTo(expected);
    }
}
