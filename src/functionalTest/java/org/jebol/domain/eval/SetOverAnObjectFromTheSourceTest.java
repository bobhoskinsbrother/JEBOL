package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SetOverAnObjectFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "set/some of [1 2 3] with {0} leaves {1}")
    @DisplayName("SET/SOME over an object writes a none and stops where the block ends")
    @CsvSource(delimiter = '|', textBlock = """
            [9]                         | [9 2 3]
            [_ 8]                       | [_ 8 3]
            reduce [none]               | [_ 2 3]
            []                          | [_ _ _]
            none                        | [_ _ _]
            [7 8 9 10]                  | [7 8 9]
            make object! [a: _ b: 8]    | [1 8 3]
            """)
    void someStopsWhereTheBlockEnds(String supplied, String expected) {
        assertThat(answerTo("o: make object! [a: 1 b: 2 c: 3] set/some o " + supplied + " values-of o"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "set of [1 2 3] with {0} leaves {1}")
    @DisplayName("without /SOME the fields past the block's end become none")
    @CsvSource(delimiter = '|', textBlock = """
            [9]                         | [9 _ _]
            []                          | [_ _ _]
            5                           | [5 5 5]
            make object! [a: _ b: 8]    | [_ 8 3]
            """)
    void plainWritesNoneBeyond(String supplied, String expected) {
        assertThat(answerTo("o: make object! [a: 1 b: 2 c: 3] set o " + supplied + " values-of o"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a field that is locked or would have no value is named as a set-word, in the fields' order")
    @CsvSource(delimiter = '|', textBlock = """
            o: make object! [a: 1 b: 2] set o reduce [1 ()]                          | [need-value b:]
            o: make object! [a: 1 b: 2] append o [c 5] set o reduce [1 2 ()]         | [need-value c:]
            o: make object! [a: 1 b: 2] protect 'o/b set o [9]                       | [locked-word b:]
            o: make object! [a: 1 b: 2] protect 'o/b set o reduce [()]               | [need-value a:]
            o: make object! [a: 1] protect 'o/a set o reduce [()]                    | [locked-word a:]
            o: make object! [a: 1] protect 'o/a set o make object! [a: 5]            | [locked-word a:]
            o: make object! [a: 1] protect 'o/a set o make object! [b: 5]            | [locked-word a:]
            """)
    void namesTheField(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} leaves {1}")
    @DisplayName("and nothing has been written by then")
    @CsvSource(delimiter = '|', textBlock = """
            protect 'o/b try [set o [9 9]]                          | [1 2]
            try [set o reduce [9 ()]]                               | [1 2]
            protect 'o/b try [set o make object! [a: 9]]            | [1 2]
            """)
    void writesNothing(String source, String expected) {
        assertThat(answerTo("o: make object! [a: 1 b: 2] " + source + " values-of o")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("in a block of words /SOME passes over nones, but not over a target that is unset")
    @CsvSource(delimiter = '|', textBlock = """
            a: 1 b: 2 set/some [a b] [] reduce [a b]                | [1 2]
            a: 1 b: 2 set/some [a b] [_ 9] reduce [a b]             | [1 9]
            a: 1 set/some [a 5] [9] a                               | 9
            e: try [set/some reduce [()] none] e/id                 | invalid-arg
            e: try [set [5] reduce [()]] reduce [e/id e/arg1]       | [invalid-arg 5]
            unset 'z e: try [set [:b] [z]] reduce [e/id e/arg1]     | [need-value :b]
            z: 7 set [:b] [z] b                                     | 7
            """)
    void wordsPassOverNones(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
