package org.jebol.domain.eval;

import org.jebol.application.InterpreterForManyCases;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatParseWalksFromTheSourceTest {

    @RegisterExtension
    static final InterpreterForManyCases CASES = new InterpreterForManyCases();

    private static String answerTo(String source) {
        return CASES.moldAll(source);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("PARSE walks a vector and an image an element at a time")
    @CsvSource(delimiter = '|', textBlock = """
            (parse make vector! [u8! [1 2]] [skip])                    | #(false)
            (parse make vector! [u8! [1 2]] [skip skip skip])          | #(false)
            (parse make vector! [u8! [1 2]] [copy x to end])           | #(true)
            (parse make vector! [u8! [97 98]] ["ab"])                  | #(true)
            (parse make vector! [u8! [97 98]] [#{6162}])               | #(true)
            (parse make vector! [i16! [97 98]] [skip skip])            | #(true)
            (parse make vector! [i32! [97 98]] [skip skip])            | #(true)
            (parse make vector! [i32! [97 98]] [skip])                 | #(false)
            (parse make vector! [i64! [97 98]] [skip skip])            | #(true)
            (parse make vector! [f64! [97 98]] [skip skip])            | #(true)
            (parse make vector! [u8! 0] [end])                         | #(true)
            (parse make vector! [u8! [97 98]] [])                      | #(false)
            (parse next make vector! [u8! [97 98]] [skip])             | #(true)
            (parse make image! 2x1 [skip skip])                        | #(true)
            (parse make image! 2x1 [skip])                             | #(false)
            (parse make vector! [u8! [97 98]] [set x skip skip] x)     | #"a"
            (parse make vector! [i8! [97 98]] [set x skip skip] x)     | #"a"
            (parse make vector! [i8! [97 98]] [copy x skip skip] x)    | #(int8! [97])
            (parse make vector! [i32! [97 98]] [set x skip skip] x)    | #"a"
            (parse make vector! [f64! [97 98]] [set x skip skip] x)    | #"^@"
            (parse make vector! [u8! [97 98]] ["AB"])                  | #(true)
            (parse/case make vector! [u8! [97 98]] ["AB"])             | #(false)
            (parse make vector! [u8! [97 98]] [#"a" #"b"])             | #(true)
            (parse make vector! [u8! [97 98]] [to #"b" skip])          | #(true)
            (parse make vector! [u8! [97 98]] [to "b" skip])           | #(true)
            (parse make vector! [u8! [97 98]] [thru "a" skip])         | #(true)
            (parse make vector! [u8! [97 98]] [to end])                | #(true)
            (parse make vector! [u8! [97 98]] [to 2 skip])             | #(true)
            (parse make vector! [u8! [97 98]] [some skip end])         | #(true)
            (parse make vector! [u8! [97 98]] [2 skip])                | #(true)
            (c: charset "ab" parse make vector! [u8! [97 98]] [2 c])   | #(true)
            (c: charset "ab" parse make vector! [u8! [97 98]] [to c skip skip]) | #(true)
            (parse make vector! [u8! [97 98]] [x: skip skip] x)        | #(uint8! [97 98])
            (parse make vector! [u8! [97 98]] [skip x: skip] x)        | #(uint8! [97 98] 2)
            (parse make vector! [u8! [97 98]] [skip x: skip :x skip])  | #(true)
            (parse make vector! [u8! [97 98]] [collect some [keep skip]]) | [#"a" #"b"]
            (parse make vector! [u8! [97 98]] [collect [keep pick to end]]) | [#"a" #"b"]
            (parse make vector! [u8! [97 98]] [quote 97 skip])         | #(false)
            (parse make vector! [u8! [97 98]] [97 skip])               | #(false)
            (parse make vector! [u8! [97 98]] [into [skip]])           | #(false)
            (v: make vector! [u8! [97 98]] parse v [remove skip skip] v) | #(uint8! [98])
            (v: make vector! [i32! [97 98]] parse v [remove skip skip] v) | #(int32! [98])
            (v: make vector! [u8! [97 98]] parse v [insert "z" skip skip] v) | #(uint8! [122 97 98])
            (v: make vector! [u8! [97 98]] parse v [insert 5 skip skip] v) | #(uint8! [53 97 98])
            (v: make vector! [u8! [97 98]] parse v [change skip "z" skip] v) | #(uint8! [122 98])
            (v: make vector! [u8! [97 98]] parse v [change skip 5 skip] v) | #(uint8! [53 98])
            (v: make vector! [u8! [97 98]] parse v [skip skip (v/1: 5)] v) | #(uint8! [5 98])
            (v: make vector! [u8! [97 98]] parse v [(append v 99) 3 skip]) | #(true)
            (v: make vector! [u8! [97 98]] parse "zz" [:v skip skip])  | #(true)
            (v: make vector! [u8! [97 98]] parse "zz" [:v "ab"])       | #(true)
            (i: make image! 2x1 parse "zz" [:i skip skip])             | #(true)
            (i: make image! 2x1 parse i [set x skip skip] x)           | #"ÿ"
            (i: make image! 2x2 parse i [4 skip])                      | #(true)
            (i: make image! 2x2 parse next i [3 skip])                 | #(true)
            (i: make image! 2x2 parse i [x: to end] x)                 | #(image! 2x2 #{FFFFFFFFFFFFFFFFFFFFFFFF})
            (i: make image! 2x2 parse i ["a"])                         | #(false)
            (i: make image! 2x2 parse i [to "a"])                      | #(false)
            (i: make image! 2x2 parse i [to #"^(ff)"])                 | #(false)
            (i: make image! 2x2 parse i [collect some [keep skip]])    | [#"ÿ" #"ÿ" #"ÿ" #"ÿ"]
            (parse make vector! [i16! [97 98]] ["ab"])                 | #(false)
            (parse make vector! [i32! [97 98]] ["ab"])                 | #(false)
            (parse make vector! [i32! [97 98]] [#"a" #"b"])            | #(false)
            (parse make vector! [i64! [97 98]] [#"a" #"b"])            | #(false)
            (parse make vector! [f32! [97 98]] [#"a" #"b"])            | #(false)
            (parse make vector! [u16! [97 98]] ["ab"])                 | #(false)
            (parse make vector! [u16! [97 98]] [to #"b" skip])         | #(false)
            (parse make vector! [u8! [233]] [#"é"])                   | #(true)
            (parse make vector! [u16! [233]] [#"é"])                  | #(true)
            (parse make vector! [u8! [195 169]] ["é"])                | #(false)
            (parse make vector! [u16! [300 98]] [set x skip skip] x)   | #","
            (parse make vector! [i32! [97 98 99 100]] [2 skip set x skip skip] x) | #"^@"
            (parse make vector! [i32! [97 98 99 100]] [collect some [keep skip]]) | [#"a" #"^@" #"^@" #"^@"]
            (parse make vector! [i32! 65537 97] [set x skip])          | #(false)
            (parse make vector! [i32! [65537 97]] [set x skip set y skip] reduce [x y]) | [#"^A" #"^@"]
            (parse make vector! [f32! [1.5 2.5]] [set x skip set y skip] reduce [x y]) | [#"^@" #"^@"]
            (parse make vector! [i8! [-1 -2]] [set x skip set y skip] reduce [x y]) | [#"ÿ" #"þ"]
            (parse make vector! [i8! [-1 -2]] [copy x to end] x)       | #(int8! [-1 -2])
            (v: make vector! [u16! [97 98]] parse v [insert "z" to end] v) | #(uint16! [122 97 98])
            (v: make vector! [i32! [97 98]] parse v [insert "z" to end] v) | #(int32! [122 97 98])
            (v: make vector! [i32! [97 98]] parse v [insert 5 to end] v) | #(int32! [53 97 98])
            (v: make vector! [i32! [97 98]] parse v [change skip "z" to end] v) | #(int32! [122 98])
            (v: make vector! [i32! [97 98]] parse v [change skip 7 to end] v) | #(int32! [55 98])
            (v: make vector! [i32! [97 98]] parse v [change skip [7] to end] v) | #(int32! [55 98])
            (v: make vector! [i32! [97 98 99]] parse v [change 2 skip "z" to end] v) | #(int32! [122 99])
            (v: make vector! [i32! [97 98 99]] parse v [skip remove skip to end] v) | #(int32! [97 99])
            (v: make vector! [i32! [97 98 99]] parse v [remove 2 skip to end] v) | #(int32! [99])
            (v: make vector! [u8! [97 98]] parse v [insert "é" to end] v) | #(uint8! [195 169 97 98])
            (v: make vector! [u8! [97 98]] parse v [insert #{0102} to end] v) | #(uint8! [48 49 48 50 97 98])
            (v: make vector! [u8! [97 98]] parse v [insert (make vector! [u8! [1 2]]) to end] v) | #(uint8! [49 32 50 97 98])
            (v: make vector! [u8! [97 98]] parse v [insert [1 2] to end] v) | #(uint8! [49 50 97 98])
            (v: make vector! [u8! [97 98]] parse v [insert 'a to end] v) | #(uint8! [97 97 98])
            (v: make vector! [u8! [97 98]] parse v [insert only 9 to end] v) | #(uint8! [57 97 98])
            (i: make image! 2x2 i/1: 1.2.3.4 parse i [set a skip set b skip set c skip set d skip] reduce [a b c d]) | [#"^C" #"^B" #"^A" #"^D"]
            (i: make image! 2x2 i/1: 1.2.3.4 parse i ["^C"])           | #(false)
            (i: make image! 2x2 i/1: 1.2.3.4 parse i ["^C^B^A" skip])  | #(true)
            (i: make image! 2x2 i/1: 1.2.3.4 parse i ["^A" to end])    | #(false)
            (i: make image! 2x2 parse i [collect [keep skip] to end])  | [#"ÿ"]
            (i: make image! 2x2 parse i [quote 5 to end])              | #(false)
            (v: make vector! [u8! [97 98]] parse v [quote #"a" skip])  | #(false)
            (v: make vector! [u8! [97 98]] parse v [quote "a" skip])   | #(false)
            (v: make vector! [u8! [97 98]] x: [] parse v [collect into x [keep skip skip]] x) | [#"a"]
            (v: make vector! [u8! [97 98]] parse v [thru 97 skip])     | #(false)
            (v: make vector! [u8! [97 98]] parse reduce [v] [into [skip skip]]) | #(false)
            (i: make image! 2x1 parse reduce [i] [into [skip skip]])   | #(false)
            """)
    void walksNumbersAndPixels(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("PARSE over a vector or an image refuses what it refuses over text")
    @CsvSource(delimiter = '|', textBlock = """
            (parse make vector! [u8! [97 98]] [vector!])               | [parse-rule #(vector!)]
            (parse make vector! [u8! [97 98]] [integer! integer!])     | [parse-rule #(integer!)]
            (parse make image! 2x1 [image!])                           | [parse-rule #(image!)]
            (parse make vector! [u8! [97 98]] [charset "ab"])          | [parse-rule charset]
            (v: protect make vector! [u8! [97 98]] parse v [remove skip to end] v) | [protected _]
            (v: protect make vector! [u8! [97 98]] parse v [insert "a" to end] v) | [protected _]
            (v: protect make vector! [u8! [97 98]] parse v [change skip "a" to end] v) | [protected _]
            (v: make vector! [u8! [97 98]] x: "" parse v [collect into x [keep skip skip]] x) | [parse-into-type _]
            (v: make vector! [u8! [97 98]] x: #{} parse v [collect into x [keep skip skip]] x) | [parse-into-type _]
            (v: make vector! [u8! [97 98]] parse v [to 'a skip])       | [parse-rule to]
            (v: make vector! [u8! [97 98]] parse v [do skip])          | [parse-rule do]
            """)
    void refusesOverNumbersAndPixels(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a word or a path gives PARSE the rule or the series it holds")
    @CsvSource(delimiter = '|', textBlock = """
            (x: "zz" parse "abc" [:x p: to end] p)                     | "zz"
            (x: "zz" parse "abc" [:x p:] p)                            | "zz"
            (x: next "zz" parse "abc" [:x p:] p)                       | #(string! "zz" 2)
            (x: "zz" parse "abc" [:x "zz" p:] p)                       | #(string! "zz" 3)
            (x: "zz" parse "abc" [:x "z" p: to end] p)                 | #(string! "zz" 2)
            (x: "zz" parse "abc" [:x skip p: to end] p)                | #(string! "zz" 2)
            (x: "zz" parse "abc" [:x skip skip p: end])                | #(false)
            (x: "abd" parse "abc" [:x "abd"])                          | #(true)
            (x: "abc" parse "abc" [:x "abc"])                          | #(true)
            (s: "abc" x: next s parse s [:x "bc"])                     | #(true)
            (s: "abc" x: next s parse s ["ab" :x "bc"])                | #(true)
            (s: "abc" parse s ["ab" x: "c" :x "c"])                    | #(true)
            (x: "zzz" parse "abc" [:x to end])                         | #(true)
            (x: "zzz" parse "abc" [:x some "z"])                       | #(true)
            (x: "zzz" parse "abc" [(1) :x some "z"])                   | #(true)
            (x: "zzz" parse "abc" [skip :x some "z"])                  | #(true)
            (x: "zzz" parse "abc" [skip :x copy y to end] y)           | "zzz"
            (x: [1 2] parse [a b] [:x 2 integer!])                     | #(true)
            (x: [1 2] parse [a b] [:x copy y to end] y)                | [1 2]
            (x: quote (1 2) parse [a b] [:x copy y to end] y)          | (1 2)
            (x: %zz parse "abc" [:x copy y to end] y)                  | %zz
            (x: "zz" parse #{01} [:x copy y to end] y)                 | "zz"
            (x: "zz" parse [a] [:x copy y to end] y)                   | "zz"
            (x: #{0102} parse "abc" [:x copy y to end] y)              | #{0102}
            (x: "" parse "abc" [:x end])                               | #(false)
            (x: "" parse "abc" [:x])                                   | #(false)
            (o: object [r: func [][5]] parse "a" [skip o/r])           | #(false)
            (x: [1 2 3] parse [[1 2]] [into [:x 3 skip]])              | #(false)
            (x: [1 2 3] parse [[1 2]] [into [:x 2 skip]])              | #(true)
            (x: [1] parse [[1 2]] [into [:x skip]])                    | #(false)
            (x: "abc" parse ["ab"] [into [:x 2 skip]])                 | #(true)
            (x: "abc" parse ["ab"] [into [:x 3 skip]])                 | #(false)
            (x: next "abc" parse "zz" [:x skip skip])                  | #(true)
            (x: next "abc" parse "zzz" [:x skip skip])                 | #(true)
            (x: next "abc" parse "zzzz" [:x skip skip])                | #(false)
            (s: "ab" x: "zzzz" parse s [(append s "cd") :x 4 skip])    | #(true)
            (s: "abcd" x: "zz" parse s [(clear s) :x 1 skip])          | #(true)
            (o: make map! [] parse [a] [o])                            | #(false)
            (o: any-type! parse [a] [o])                               | #(true)
            (o: make image! 1x1 parse [a] [o])                         | #(false)
            (o: make vector! [u8! [97]] parse [a] [o])                 | #(false)
            (o: charset "a" parse [a] [o])                             | #(false)
            (o: quote a: parse [a] [o])                                | #(true)
            (o: quote 'a parse [a] [o])                                | #(true)
            (o: make object! [a: 1] parse "a" [o/a skip])              | #(true)
            (o: make object! [a: 1] parse "a" [o/a o/a skip])          | #(true)
            (o: make object! [a: func [][5]] parse [x] [o/a])          | #(false)
            (o: make object! [a: func [][5]] parse [x] [to o/a])       | #(false)
            (o: make object! [a: func [][5]] parse [x] [quote o/a])    | #(false)
            (o: make object! [a: func [][5]] parse [x] [2 o/a])        | #(false)
            (o: make object! [a: func [][5]] parse "x" [insert o/a])   | #(false)
            (o: make object! [a: func [][5]] parse "x" [change skip o/a]) | #(true)
            (o: make object! [a: func [][5]] s: "x" parse s [change skip (o/a)] s) | "5"
            (o: make object! [a: func [][5]] parse "x" [o/a: skip])    | #(true)
            """)
    void followsWhatWordsAndPathsHold(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("PARSE names the word that holds what is no rule and no series")
    @CsvSource(delimiter = '|', textBlock = """
            (o: object [r: func [][5]] parse "a" [o/r skip])           | [parse-rule o/r]
            (o: object [r: func [][5]] parse "a" [some o/r])           | [parse-rule o/r]
            (o: object [r: func [][5]] parse "a" [to o/r])             | [parse-rule to]
            (o: object [r: func [][5]] parse "a" [copy x o/r])         | [parse-rule o/r]
            (g: make gob! [] parse "ab" [:g skip])                     | [parse-series :g]
            (g: make gob! [] parse "ab" [g skip])                      | [parse-rule g]
            (o: object [] parse "ab" [o])                              | [parse-rule o]
            (o: object [] parse [a] [o])                               | [parse-rule o]
            (o: object [] parse reduce [o] [o])                        | [parse-rule o]
            (o: make error! "x" parse "ab" [o])                        | [parse-rule o]
            (o: make error! "x" parse [a] [o])                         | [parse-rule o]
            (o: make map! [] parse "ab" [o])                           | [parse-rule #(map! [])]
            (o: make gob! [] parse [a] [o])                            | [parse-rule o]
            (o: make event! [] parse "ab" [o])                         | [parse-rule o]
            (o: make event! [] parse [a] [o])                          | [parse-rule o]
            (o: system/ports/system parse "ab" [o])                    | [parse-rule o]
            (o: system/ports/system parse [a] [o])                     | [parse-rule o]
            (o: make struct! [a [int32!]] parse [a] [o])               | [parse-rule o]
            (o: make struct! [a [int32!]] parse "a" [o])               | [parse-rule o]
            (o: integer! parse "a" [o])                                | [parse-rule #(integer!)]
            (o: make image! 1x1 parse "a" [o])                         | [parse-rule #(image! 1x1 #{FFFFFF})]
            (o: make vector! [u8! [97]] parse "a" [o])                 | [parse-rule #(uint8! [97])]
            (o: make vector! [u8! [97]] parse #{61} [o])               | [parse-rule #(uint8! [97])]
            (o: 1x1 parse "a" [o])                                     | [parse-rule 1x1]
            (o: 1.5 parse "a" [o])                                     | [parse-rule 1.5]
            (o: #(true) parse "a" [o])                                 | [parse-rule #(true)]
            (o: 1:00 parse "a" [o])                                    | [parse-rule 1:00]
            (o: 1.2.3 parse "a" [o])                                   | [parse-rule 1.2.3]
            (o: quote a/b parse "a" [o])                               | [parse-rule a/b]
            (o: quote a: parse "a" [o])                                | [parse-rule a:]
            (o: quote a parse [a] [o])                                 | [parse-rule o]
            (o: quote /a parse "/a" [o])                               | [parse-rule /a]
            (o: #a parse "a" [o])                                      | [parse-rule #a]
            (o: system/modules/mezz parse "a" [o])                     | [invalid-path system/modules/mezz]
            (o: module [][a: 1] parse [a] [o])                         | [parse-rule o]
            (o: make object! [a: 1] parse "a" [o/a])                   | [parse-end o/a]
            (o: make object! [a: func [][5]] parse [x] [into o/a])     | [parse-rule into]
            (o: make object! [a: func [][5]] parse "x" [2 o/a])        | [parse-rule o/a]
            (o: make object! [a: func [][5]] parse "x" [:o/a])         | [parse-series :o/a]
            (o: make object! [a: func [/r][5]] parse "x" [o/a/r])      | [parse-rule o/a/r]
            """)
    void refusesWhatWordsAndPathsHold(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
