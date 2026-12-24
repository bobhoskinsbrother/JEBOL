package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatTextIsReadAsFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a tuple's missing numbers are zero")
    @CsvSource(delimiter = '|', textBlock = """
            to tuple! "1..2"                                           | 1.0.2
            to tuple! "1.."                                            | 1.0.0
            to tuple! ".1"                                             | 0.1.0
            to tuple! "1...4"                                          | 1.0.0.4
            to tuple! "1.2"                                            | 1.2.0
            """)
    void readsTuples(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("an infinity must be the whole of the text and no percent, and a tuple holds twelve numbers to 255")
    @CsvSource(delimiter = '|', textBlock = """
            to decimal! "1x1.#INF"                                     | [bad-make-arg #(decimal!)]
            to decimal! "1x-1.#NaN"                                    | [bad-make-arg #(decimal!)]
            to percent! "1x1.#INF"                                     | [bad-make-arg #(percent!)]
            to percent! "1.#INF%"                                      | [bad-make-arg #(percent!)]
            to tuple! "1.2.a"                                          | [bad-make-arg #(tuple!)]
            to tuple! "1.256"                                          | [bad-make-arg #(tuple!)]
            to tuple! "1.2.3.4.5.6.7.8.9.10.11.12.13"                  | [bad-make-arg #(tuple!)]
            """)
    void refusesNumbers(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a tag that never ends is text without its bracket")
    @CsvSource(delimiter = '|', textBlock = """
            load/as {a<b} 'markup                                      | ["a" "b"]
            load/as {<a} 'markup                                       | ["a"]
            load/as {<a b="x} 'markup                                  | [{a b="x}]
            load/as {<!-- x} 'markup                                   | ["!-- x"]
            load/as {<!--} 'markup                                     | ["!--"]
            load/as {<!-->} 'markup                                    | [<!-->]
            load/as {<!--->} 'markup                                   | [<!--->]
            load/as {<!---->x} 'markup                                 | [<!----> "x"]
            load/as {<!-- a>b -->c} 'markup                            | [<!-- a>b --> "c"]
            load/as {<!-- a>b} 'markup                                 | ["!-- a>b"]
            load/as {<!-- 'a -->c} 'markup                             | [<!-- 'a --> "c"]
            load/as {<é>x} 'markup                                    | [<é> "x"]
            load/as {<_a>x<1>y<*z>w} 'markup                           | ["<_a>x<1>y" <*z> "w"]
            load/as {<a><b>} 'markup                                   | [<a> <b>]
            load/as {a<} 'markup                                       | ["a<"]
            load/as {x<!} 'markup                                      | ["x" "!"]
            load/as {<a b='c>'>d} 'markup                              | [<a b='c>'> "d"]
            """)
    void readsMarkup(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("COLLECT-WORDS/DEEP looks into blocks and parens and not into paths")
    @CsvSource(delimiter = '|', textBlock = """
            collect-words/deep [a [b (c)] d/e 'f/g :h/i j/k:]          | [a b c]
            collect-words/deep/set [a: [b: (c:)] d/e:]                 | [a b c]
            words-of func [a /local b][c: d/e]                         | [a /local b]
            """)
    void collectsWords(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a ref with a space past ASCII is written as it is")
    @CsvSource(delimiter = '|', textBlock = """
            "@a" = copy/part mold to ref! "a^(2028)b" 2                | #(true)
            "@a" = copy/part mold to ref! "a^(A0)b" 2                  | #(true)
            "@a" = copy/part mold to ref! "a^(3000)b" 2                | #(true)
            "@a" = copy/part mold to ref! "a^(85)b" 2                  | #(true)
            mold to ref! "aéb"                                        | "@aéb"
            mold to ref! "a b"                                         | {#(ref! "a b")}
            mold to ref! "a@b"                                         | {#(ref! "a@b")}
            mold to ref! "a^/b"                                        | {#(ref! "a^^/b")}
            mold to ref! "a[b"                                         | {#(ref! "a[b")}
            """)
    void moldsRefs(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a date with a zone seeds RANDOM by its universal time")
    @CsvSource(delimiter = '|', textBlock = """
            random/seed 31-Dec-1999/23:59:59+2:00 random 100000        | 48998
            random/seed 31-Dec-1999/21:59:59 random 100000             | 48998
            random/seed 28-Feb-2100/0:00-3:30 random 100000            | 84975
            random/seed 1-Jan-2020/23:00-2:00 random 100000            | 66775
            random/seed 1-Jan-2020 random 100000                       | 61028
            """)
    void seedsFromDates(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
