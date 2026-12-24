package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SortingTextChecksItsComparatorFirstFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a record of text is one comparison never made, and its comparator is refused all the same")
    @CsvSource(delimiter = '|', textBlock = """
            sort/skip/compare "ba" 2 func [a [string!] b][a < b]       | [expect-arg #(function!)]
            sort/skip/compare #{6162} 2 func [a [string!] b][a < b]    | [expect-arg #(function!)]
            sort/compare "ab" func [a [string!] b][a < b]              | [expect-arg #(function!)]
            sort/compare "ab" func [a b [string!]][a < b]              | [expect-arg #(function!)]
            sort/compare [1 2] func [a [string!] b][a < b]             | [expect-arg #(function!)]
            sort/all/compare "ba" 5                                    | [bad-refines _]
            sort/skip/compare/all "ba" 2 1                             | [bad-refines _]
            """)
    void refusesBeforeComparing(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("what is too short to compare is left as it is")
    @CsvSource(delimiter = '|', textBlock = """
            sort/compare "" func [a [string!] b][a < b]                | ""
            sort/compare "b" func [a [string!] b][a < b]               | "b"
            sort/part/compare "ba" 0 func [a [string!] b][a < b]       | "ba"
            sort/compare #{61} func [a [string!] b][a < b]             | #{61}
            sort/compare [1] func [a [string!] b][a < b]               | [1]
            sort/compare [] func [a [string!] b][a < b]                | []
            sort/skip/compare [1 2] 2 func [a [string!] b][a < b]      | [1 2]
            sort/compare "ba" func [a [char!] b][a < b]                | "ab"
            sort/compare "bca" func [a b][a < b]                       | "abc"
            """)
    void sortsWhatNeedsNoComparing(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
