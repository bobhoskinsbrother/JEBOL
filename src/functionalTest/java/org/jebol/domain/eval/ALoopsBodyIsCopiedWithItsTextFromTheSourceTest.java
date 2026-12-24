package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ALoopsBodyIsCopiedWithItsTextFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a loop with a word of its own leaves the text and bytes written in its body alone")
    @CsvSource(delimiter = '|', textBlock = """
            b: [append "" c] foreach c [1 2] b b                          | [append "" c]
            b: [append #{} c] foreach c [1 2] b b                         | [append #{} c]
            b: [append #{} c] map-each c [1 2] b b                        | [append #{} c]
            b: [append #{} c] for c 1 2 1 b b                             | [append #{} c]
            repeat c 2 b: [append "" c] b                                 | [append "" c]
            x: [] loop 2 [foreach c [1] [append x append "" 1]] x         | ["1" "1"]
            b: compose/only [head append (next [1 2]) c] map-each c [5 6] b | [[1 2 5 6] [1 2 5 6]]
            """)
    void copiesTheLoopsBody(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a function copied or made from another has its own text")
    @CsvSource(delimiter = '|', textBlock = """
            f: func [c] [append "" c] g: copy :f f 1 g 2                  | "2"
            f: func [c] [append "" c] g: make :f [] f 1 g 2               | "2"
            f: func [c] [append "" c] g: make :f [[c d]] f 1 g 2 3        | "2"
            f: func [c] [append "" c] same? :f copy :f                    | #(false)
            f: closure [c] [c] g: make :f [[c d]] closure? :g             | #(true)
            """)
    void copiesFunctions(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("SPEC-OF, BODY-OF and WORDS-OF give copies bound to nothing")
    @CsvSource(delimiter = '|', textBlock = """
            f: func ["doc" c] [c] append first spec-of :f "x" spec-of :f  | ["doc" c]
            x: context [a: 5 f: func [] [a]] context? first body-of get in x 'f | _
            context? first words-of func [a] [a]                          | _
            same? spec-of :append spec-of :append                         | #(false)
            """)
    void reflectsCopies(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("an object made from another keeps what stands before a field's position")
    @CsvSource(delimiter = '|', textBlock = """
            x: context [s: next "abc"] y: make x [] head y/s              | "abc"
            x: context [s: next [a b c]] y: make x [] index? y/s          | 2
            x: context [s: next #{010203}] y: make x [] head y/s          | #{010203}
            b: reduce [make bitset! 8] same? b/1 first copy/deep b        | #(true)
            """)
    void keepsPositions(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
