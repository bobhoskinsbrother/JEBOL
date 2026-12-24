package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OnlyAWordOrAGetWordNamesARefinementFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a refinement written as a lit-word, set-word, issue, refinement or number is a bad one")
    @CsvSource(delimiter = '|', textBlock = """
            v: func [a /b][a] v/'b 1                                   | [bad-refine 'b]
            v: func [a /b][a] v/b/'c 1                                 | [bad-refine 'c]
            v: func [a /b][a] v/'c/b 1                                 | [bad-refine 'c]
            v: func [a /b][a] v/#b 1                                   | [bad-refine #b]
            v: func [a /b][a] v/1 1                                    | [bad-refine 1]
            v: func [a /b][a] v/c 1                                    | [no-refine v]
            v: does [5] v/'b                                           | [bad-refine 'b]
            append/'only [1] [2]                                       | [bad-refine 'only]
            append/(first [only:]) [1] [2]                             | [bad-refine (first [only:])]
            copy/'part "abc" 2                                         | [bad-refine 'part]
            do reduce [to path! reduce [:append quote /only] [1] [2]]  | [bad-refine /only]
            o: context [f: func [a /b][a]] o/f/'b 1                    | [bad-refine 'b]
            """)
    void refuses(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a word and a get-word name one")
    @CsvSource(delimiter = '|', textBlock = """
            v: func [a /b][reduce [a b]] v/b 1                         | [1 #(true)]
            v: func [a /b][reduce [a b]] b: true v/:b 1                | [1 #(true)]
            v: func [a /b][reduce [a b]] b: false v/:b 1               | [1 _]
            append/only [1] [2]                                        | [1 [2]]
            """)
    void takes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
