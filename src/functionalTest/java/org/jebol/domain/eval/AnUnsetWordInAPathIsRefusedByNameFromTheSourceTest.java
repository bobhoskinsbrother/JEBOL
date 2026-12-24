package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnUnsetWordInAPathIsRefusedByNameFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a word with no value is refused and named as it is written")
    @CsvSource(delimiter = '|', textBlock = """
            a: 1 unset 'a get #a                                       | [no-value #a]
            a: 1 unset 'a get 'a                                       | [no-value a]
            a: 1 unset 'a get first [a:]                               | [no-value a:]
            a: 1 unset 'a get first [:a]                               | [no-value :a]
            a: 1 unset 'a get first ['a]                               | [no-value 'a]
            a: 1 unset 'a get /a                                       | [no-value /a]
            a: 1 unset 'a b: [1 2] b/:a                                | [no-value :a]
            a: 1 unset 'a b: [1 2] b/:a: 5                             | [no-value :a]
            a: 1 unset 'a o: make object! [x: 1] o/:a                  | [no-value :a]
            a: 1 unset 'a o: make object! [x: 1] o/:a: 5               | [no-value :a]
            a: 1 unset 'a s: make struct! [a [int8!]] s/:a             | [no-value :a]
            a: 1 unset 'a s: make struct! [a [int8!]] s/:a: 5          | [no-value :a]
            a: 1 unset 'a m: #[x 1] m/:a                               | [no-value :a]
            a: 1 unset 'a m: #[x 1] m/:a: 5                            | [no-value :a]
            a: 1 unset 'a t: 5:10 t/:a                                 | [no-value :a]
            a: 1 unset 'a t: 5:10 t/:a: 5                              | [no-value :a]
            a: 1 unset 'a t: "abc" t/:a                                | [no-value :a]
            a: 1 unset 'a t: "abc" t/:a: #"x"                          | [no-value :a]
            a: 1 unset 'a t: [[1]] t/:a/1                              | [no-value :a]
            a: 1 unset 'a t: [[1]] t/:a/1: 5                           | [no-value :a]
            a: 1 unset 'a t: %abc t/:a                                 | [no-value :a]
            a: 1 unset 'a g: make gob! [] g/:a                         | [no-value :a]
            a: 1 unset 'a g: make gob! [] g/:a: 5                      | [no-value :a]
            a: 1 unset 'a i: make image! 1x1 i/:a                      | [no-value :a]
            a: 1 unset 'a d: 1-Jan-2020 d/:a                           | [no-value :a]
            a: 1 unset 'a e: make event! [] e/:a                       | [no-value :a]
            a: 1 unset 'a c: charset "a" c/:a                          | [no-value :a]
            a: 1 unset 'a a/1                                          | [no-value a]
            a: 1 unset 'a a/1: 5                                       | [no-value a]
            a: 1 unset 'a :a/1                                         | [no-value a]
            a: 1 unset 'a parse "a" [thru :a]                          | [parse-rule thru]
            """)
    void refusesUnsetWord(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a paren that gives nothing selects nothing")
    @CsvSource(delimiter = '|', textBlock = """
            b: [1 2] b/(())                                            | _
            m: #[x 1] m/(())                                           | _
            a: 1 unset 'a get/any #a                                   | #(unset)
            a: none b: [1 2] b/:a                                      | _
            """)
    void readsParen(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
