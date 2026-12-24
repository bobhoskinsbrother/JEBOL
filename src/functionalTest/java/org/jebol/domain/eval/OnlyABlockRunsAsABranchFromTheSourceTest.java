package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OnlyABlockRunsAsABranchFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("CASE returns a paren or a path it is given as a branch without running it")
    @CsvSource(delimiter = '|', textBlock = """
            case [true quote (1 + 1)]                     | (1 + 1)
            v: quote (1 + 1) case [true :v]               | (1 + 1)
            v: quote (1 + 1) case/all [true :v]           | (1 + 1)
            v: quote (1 + 1) case [false 1 'x :v]         | (1 + 1)
            v: 'a/b case [true :v]                        | a/b
            case/all [true [1] true quote (2)]            | (2)
            v: [1 + 1] case [true v]                      | 2
            case [true (1 + 1)]                           | 2
            case [true ([1 + 1])]                         | 2
            """)
    void caseRunsBlocksAlone(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("SWITCH runs its default only when that is a block")
    @CsvSource(delimiter = '|', textBlock = """
            switch/default 3 [1 [2]] quote (2 + 3)        | _
            v: 'a/b switch/default 3 [1 [2]] :v           | _
            switch/default 3 [1 [2]] [9]                  | 9
            switch/default 1 [1 [2]] quote (2 + 3)        | 2
            """)
    void switchRunsBlocksAlone(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("REWORD puts a paren among its values into the text as it stands")
    @CsvSource(delimiter = '|', textBlock = """
            reword/only "$a" ["a" ("B" "C")]              | "B C"
            reword/only "$a" ["a" (["B" "C"])]            | "B C"
            reword/only "$a" ["a" (reduce ["B" 1 2])]     | "reduce B 1 2"
            reword "$a" ["a" ("B" "C")]                   | "C"
            """)
    void rewordKeepsParens(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
