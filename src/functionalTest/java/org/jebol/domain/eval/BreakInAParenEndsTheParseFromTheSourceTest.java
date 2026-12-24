package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BreakInAParenEndsTheParseFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("BREAK in a paren ends the parse, which is none or the value given")
    @CsvSource(delimiter = '|', textBlock = """
            parse "a" [(break)]                         | _
            parse "ab" [skip (break) skip]              | _
            parse "ab" [some [skip (break)]]            | _
            parse/case "ab" [some [skip (break)]]       | _
            parse "ab" [skip [(break)] skip]            | _
            parse "ab" [collect [skip (break)]]         | _
            parse "ab" [copy x (break) skip]            | _
            parse [[a]] [into [skip (break)]]           | _
            parse "ab" [skip if (break) skip]           | _
            parse "ab" [insert (break) 2 skip]          | _
            parse "ab" [return (break)]                 | _
            parse "ab" [(do [break])]                   | _
            parse "a" [(break/return 5)]                | 5
            parse "ab" [(break/return 'done)]           | done
            """)
    void endsTheParse(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("the loop around the parse goes on")
    @CsvSource(delimiter = '|', textBlock = """
            n: 0 loop 2 [parse "aa" [(break)] n: n + 1] n             | 2
            n: 0 loop 2 [parse "aa" [(break/return 5)] n: n + 1] n    | 2
            x: 0 parse "aaa" [some [skip (x: x + 1 if x = 2 [break])]] x | 2
            """)
    void leavesTheLoopRunning(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("CONTINUE, RETURN and THROW in a paren pass the parse by")
    @CsvSource(delimiter = '|', textBlock = """
            n: 0 loop 2 [parse "aa" [(continue)] n: n + 1] n          | 0
            f: does [parse "aa" [(return 5)] 7] f                     | 5
            catch [parse "aa" [(throw 5)] 7]                          | 5
            catch/name [parse "aa" [(throw/name 5 'a)] 7] 'a          | 5
            """)
    void passesOtherSignalsOn(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("BREAK in a value REWORD works out leaves nothing of the text")
    @CsvSource(delimiter = '|', textBlock = """
            empty? reword "$a" [a [break]]     | #(true)
            empty? reword "$a" ["a" [break]]   | #(true)
            split "a b" [(break)]              | []
            """)
    void endsTheLibraryFunctionsThatParse(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
