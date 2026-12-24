package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatParsePutsInFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("INSERT and CHANGE in a rule put in what INSERT and CHANGE do")
    @CsvSource(delimiter = '|', textBlock = """
            (s: "ab" parse s [insert [1 2] to end] s)                  | "12ab"
            (s: "ab" parse s [insert [1 [2 "x"]] to end] s)            | "12 xab"
            (s: "ab" parse s [insert (quote (1 2)) to end] s)          | "1 2ab"
            (s: "ab" parse s [insert (quote a/b) to end] s)            | "a/bab"
            (s: "ab" parse s [insert #"x" to end] s)                   | "xab"
            (s: "ab" parse s [insert <x> to end] s)                    | "<x>ab"
            (s: "ab" parse s [insert only [1 2] to end] s)             | "12ab"
            (s: "ab" parse s [insert none to end] s)                   | "noneab"
            (s: "ab" parse s [insert (none) to end] s)                 | "noneab"
            (s: "ab" parse s [insert (1x2) to end] s)                  | "1x2ab"
            (s: "ab" parse s [insert (object [a: 1]) to end] s)        | "a: 1ab"
            (s: "ab" parse s [insert (#{0102}) to end] s)              | "0102ab"
            (s: "ab" parse s [insert (quote x:) to end] s)             | "xab"
            (s: "ab" parse s [insert (quote #x) to end] s)             | "xab"
            (s: "ab" parse s [insert (%x) to end] s)                   | "xab"
            (s: "ab" parse s [insert (a@b) to end] s)                  | "a@bab"
            (s: "ab" parse s [insert (@b) to end] s)                   | "bab"
            (s: "ab" parse s [insert (next "xyz") to end] s)           | "yzab"
            (s: "ab" parse s [change skip [1 2] to end] s)             | "12b"
            (s: "ab" parse s [change skip (integer!) to end] s)        | "integer!b"
            (s: "ab" parse s [change skip (func [][1]) to end] s)      | "make function! [[][1]]b"
            (s: #{6162} parse s [insert [1 2] to end] s)               | #{01026162}
            (s: #{6162} parse s [insert "é" to end] s)                | #{C3A96162}
            (s: #{6162} parse s [insert #"é" to end] s)               | #{C3A96162}
            (s: #{6162} parse s [insert 5 to end] s)                   | #{056162}
            (s: #{6162} parse s [insert <a> to end] s)                 | #{616162}
            (s: [a b] parse s [insert (quote (1 2)) to end] s)         | [1 2 a b]
            (s: [a b] parse s [insert (quote a/b) to end] s)           | [a b a b]
            (s: [a b] parse s [insert (make hash! [1 2]) to end] s)    | [1 2 a b]
            (s: [a b] parse s [insert (none) to end] s)                | [_ a b]
            (x: 5 s: [a b] parse s [insert x to end] s)                | [5 a b]
            (x: 5 s: [a b] parse s [insert 'x to end] s)               | [x a b]
            (x: 5 s: [a b] parse s [insert :x to end] s)               | [:x a b]
            (x: [1 2] s: [a b] parse s [insert x to end] s)            | [1 2 a b]
            (x: [1 2] s: [a b] parse s [insert only x to end] s)       | [[1 2] a b]
            (s: quote (a b) parse s [insert [1] to end] s)             | (1 a b)
            (s: quote a/b parse s [insert [1] to end] s)               | #(path! [1 a b])
            (s: make hash! [a b] parse s [insert [1] to end] s)        | #(hash! [1 a b])
            (s: %ab parse s [insert "1" to end] s)                     | %1ab
            (s: <ab> parse s [insert "1" to end] s)                    | <1ab>
            (s: a@b parse s [insert "1" to end] s)                     | 1a@b
            (s: [a b c] parse s [p: skip skip change p 9 skip] s)      | [9 c]
            (s: [a b c] parse s [p: skip skip change :p 9 skip] s)     | [9 c]
            (s: [a b c] parse s [p: skip skip change p [8 9] skip] s)  | [8 9 c]
            (s: [a b c] parse s [p: skip skip insert p 9 skip] s)      | [a b a b c c]
            (s: [a b c] parse s [p: skip skip insert :p 9 skip] s)     | [a b :p c]
            (s: [a b c] x: tail s parse s [change x 9 to end] s)       | [9]
            (s: [a b c] x: tail s parse s [change :x 9 to end] s)      | [9]
            (s: [a b c] x: [z] parse s [change :x 9 to end] s)         | [a b c]
            (s: "abc" parse s [some [insert "-" skip]] s)              | "-a-b-c-"
            (s: "abc" parse s [change 2 skip "x" to end] s)            | "xc"
            (s: "abc" parse s [change [2 skip] "x" to end] s)          | "xc"
            (s: "abc" parse s [change some skip "x"] s)                | "x"
            (s: "abc" parse s [change to "c" "x" to end] s)            | "xc"
            (s: "abc" parse s [change copy y skip (uppercase y) to end] s) | "Abc"
            (s: "abc" parse s [change] s)                              | "abc"
            (parse "ab" [change "a" "x" skip])                         | #(true)
            (s: "ab" parse s [change "a" "xyz" skip] s)                | "xyzb"
            (s: "ab" parse s [change skip (1 + 1) skip] s)             | "2b"
            (s: [1 2] parse s [change integer! "x" integer!] s)        | ["x" 2]
            (s: [1 2] parse s [change integer! [x y] integer!] s)      | [x y 2]
            (s: "ab" parse s [insert "x" "ab"] s)                      | "xab"
            (s: [1] parse s [insert only [a] integer!] s)              | [[a] 1]
            (s: [1] parse s [insert [a] integer!] s)                   | [a 1]
            """)
    void putsIn(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("INSERT and CHANGE in a rule refuse what cannot go in")
    @CsvSource(delimiter = '|', textBlock = """
            (s: #{6162} parse s [insert 500 to end] s)                 | [out-of-range 500]
            (s: #{6162} parse s [insert (1.5) to end] s)               | [invalid-arg 1.5]
            (s: #{6162} parse s [insert 'a to end] s)                  | [invalid-arg 'a]
            (s: #{6162} parse s [insert (none) to end] s)              | [invalid-arg _]
            (s: [a b] parse s [insert (#(unset)) to end] s)            | [no-value (#(unset))]
            (s: [a b] parse s [insert (()) to end] s)                  | [no-value (())]
            (x: 5 s: [a b] parse s [insert quote x to end] s)          | [parse-rule quote]
            (s: [a b c] x: [z] parse s [change x 9 to end] s)          | [parse-rule z]
            (s: "abc" parse s [change skip zork] s)                    | [no-value zork]
            (s: "abc" parse s [insert zork] s)                         | [no-value zork]
            (s: "abc" parse s [insert to] s)                           | [parse-rule to]
            (s: "abc" parse s [insert skip] s)                         | [parse-rule skip]
            (s: [1 2] parse s [change only integer! [x y] integer!] s) | [parse-rule only]
            (s: protect "ab" parse s [insert "x" "ab"] s)              | [protected _]
            (s: protect "ab" parse s [change "a" "b" "b"] s)           | [protected _]
            (s: protect [1] parse s [change integer! 5] s)             | [protected _]
            (s: protect [1] parse s [insert 5 integer!] s)             | [protected _]
            """)
    void refusesToPutIn(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
