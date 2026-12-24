package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AFunctionsParametersAreReadBeforeItsBodyFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a wrong parameter is the error even where the body is wrong too")
    @CsvSource(delimiter = '|', textBlock = """
            make function! [[%f] *]                      | bad-func-def
            make function! [[%f] [x] 5]                  | bad-func-def
            make closure! [[%f] 5]                       | bad-func-def
            to function! [[%f] 5]                        | bad-func-def
            make function! [[x x] 5]                     | dup-vars
            make function! [[x [zork!]] 5]               | invalid-arg
            g: func [a] [a] make :g [[%f] *]             | bad-func-def
            make function! [[x] 5]                       | bad-make-arg
            make function! [[%f]]                        | bad-make-arg
            g: func [a] [a] make :g [[x] 5]              | cannot-use
            """)
    void readsParametersFirst(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] e/id")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused")
    @DisplayName("the definition, the parameters and the body are blocks and nothing else")
    @CsvSource({
            "make function! quote ([x] [x])",
            "make function! [(x) [x]]",
            "make function! [[x] (x)]",
            "make closure! [(x) [x]]"})
    void takesBlocksAlone(String source) {
        assertThat(answerTo("e: try [" + source + "] e/id")).isEqualTo("bad-make-arg");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("the definition is read from its head, and two items must be left from its position")
    @CsvSource(delimiter = '|', textBlock = """
            spec-of make function! next [[x] [y] 5]                       | [x]
            f: make function! reduce [next [a b] next [1 2]] f 3 4        | 2
            e: try [make function! next [[x] [x]]] e/id                   | bad-make-arg
            e: try [make function! next [1 [x] [x]]] e/id                 | bad-make-arg
            """)
    void readsFromTheHead(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
