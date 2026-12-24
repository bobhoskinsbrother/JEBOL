package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AComparatorsNumberOrdersASeriesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    private static final String DIFFERENCE =
            "difference-of: func [a b] [(to integer! a) - to integer! b] ";

    @ParameterizedTest(name = "sort/compare {0} is {1}")
    @DisplayName("a negative number puts the later first in a string or a binary, and a positive one in a block")
    @CsvSource(delimiter = '|', textBlock = """
            "cab"                    | "abc"
            "čaé"                    | "aéč"
            #{030102}                | #{010203}
            [#"c" #"a" #"b"]         | [#"c" #"b" #"a"]
            [3 1 2]                  | [3 2 1]
            """)
    void readsTheSign(String series, String expected) {
        assertThat(answerTo(DIFFERENCE + "sort/compare " + series + " :difference-of")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "sort/compare {0} func [a b] [{1}] is {2}")
    @DisplayName("only a logic, a whole number and a decimal move anything")
    @CsvSource(delimiter = '|', textBlock = """
            "cab"    | -1       | "bac"
            "cab"    | -0.5     | "bac"
            "cab"    | 0.5      | "cab"
            "cab"    | 0        | "cab"
            "cab"    | none     | "cab"
            [3 1 2]  | 1        | [2 1 3]
            [3 1 2]  | -1       | [3 1 2]
            [3 1 2]  | 50%      | [3 1 2]
            [3 1 2]  | $1       | [3 1 2]
            [3 1 2]  | a < b    | [1 2 3]
            """)
    void ignoresOtherAnswers(String series, String body, String expected) {
        assertThat(answerTo("sort/compare " + series + " func [a b] [" + body + "]")).isEqualTo(expected);
    }
}
