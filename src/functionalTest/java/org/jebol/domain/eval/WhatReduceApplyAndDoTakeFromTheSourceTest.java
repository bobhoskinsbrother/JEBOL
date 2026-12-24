package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatReduceApplyAndDoTakeFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("REDUCE/ONLY evaluates words and paths and keeps the words it is given")
    @CsvSource(delimiter = '|', textBlock = """
            (a: 1 w: [b] reduce/only [a b] w)                          | [1 b]
            (a: [1 2] reduce/only [a/1 a/2] [])                        | [1 2]
            (a: 1 x: [] reduce/only/into [a b] [b] x x)                | [1 b]
            (a: [1 2] reduce/only [a/1 :a/2 'a/1 a/1:] [])             | [1 :a/2 'a/1 a/1:]
            (a: [1 2] f: func [x][x] o: object [g: :f] reduce/only [o/g 5] []) | [#(function! [[x][x]]) 5]
            (a: [1 2] f: func [x][x] o: object [g: :f] reduce/only [:o/g 5] []) | [:o/g 5]
            (o: object [a: 1] reduce/only [o/a o/b] [o])               | [o/a o/b]
            (o: object [a: 1] reduce/only [o/a] [a])                   | [1]
            (a: [1 2] reduce/only [(1 + 1) [a] a/(1 + 1) a/3] [])      | [(1 + 1) [a] 2 _]
            (a: 1 reduce/only [a :a 'a a: #a /a] [])                   | [1 :a 'a a: #a /a]
            (a: 1 reduce/only [a :a 'a a: #a /a] [a])                  | [a :a 'a a: #a /a]
            (a: 1 reduce/only [a :a A] [A])                            | [a :a A]
            (a: 1 reduce/only [zork] [zork])                           | [zork]
            (reduce/only [none true false integer!] [])                | [_ #(true) #(false) #(integer!)]
            (reduce/only [none true false integer!] [none true])       | [none true #(false) #(integer!)]
            (b: 3 reduce/only next [a b none] next [none b])           | [b _]
            """)
    void reducesOnlyWhatIsNotKept(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("REDUCE/ONLY refuses a word without a value and anything but a block of words")
    @CsvSource(delimiter = '|', textBlock = """
            (a: 1 b: #(unset) reduce/only [a b c 1 + 1] [])            | [need-value b:]
            (a: 1 b: 2 reduce/only [a b c 1 + 1] none)                 | [no-value c]
            (a: 1 b: 2 reduce/only [a b 'c :a a: a/b #a /a] [b])       | [bad-path-type a/b]
            (a: 1 w: [b] reduce/only [a b] 'w)                         | [expect-arg reduce]
            (a: 1 w: 5 reduce/only [a b] w)                            | [expect-arg reduce]
            (a: 1 w: #(unset) reduce/only [a w] [])                    | [need-value w:]
            (o: object [a: 1] reduce/only [o/a o/b] [])                | [invalid-path o/b]
            (a: 1 reduce/only [zork] [])                               | [no-value zork]
            """)
    void refusesToReduceOnly(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("APPLY gives each argument its place, and an unset turns a refinement on")
    @CsvSource(delimiter = '|', textBlock = """
            (catch [apply :add [1 throw 5]])                           | 5
            (apply :add [1 2 3])                                       | 3
            (apply/only :add [1 2 3])                                  | 3
            (apply :do [:add 1 2])                                     | 3
            (apply/only :do reduce [:add 1 2])                         | 3
            (apply/only :do reduce [:negate 1])                        | -1
            (apply :do reduce [:negate 1])                             | -1
            (b: make block! 300 loop 300 [append b 1] apply/only :add b) | 2
            (b: make block! 300 loop 300 [append b 1] apply :add b)    | 2
            (b: make block! 3000 loop 3000 [append b 1] apply/only :add b) | 2
            (f: func [a b][reduce [a b]] apply :f next [1 2 3])        | [2 3]
            (f: func [a /b c][reduce [a b c]] apply :f [1 true 3])     | [1 #(true) 3]
            (f: func [a /b c][reduce [a b c]] apply :f [1 none 3])     | [1 _ _]
            (f: func [a /b c][reduce [a b c]] apply :f [1 #(unset) 3]) | [1 #(true) 3]
            (f: func [a /b c][reduce [a b c]] apply :f [1 7 3])        | [1 #(true) 3]
            (f: func [a /b c][reduce [a b c]] apply/only :f [1 7 3])   | [1 #(true) 3]
            (f: func [a /b c][reduce [a b c]] apply :f [])             | [_ _ _]
            (f: func [a [integer!] /b][a] apply :f [1 "x"])            | 1
            (f: func [a /b c][reduce [a b c]] apply :f [1 #(unset)])   | [1 #(true) _]
            (f: func [a /b c][reduce [a b c]] apply :f reduce [1 #(unset) 3]) | [1 #(true) 3]
            (f: func [a /b c][reduce [a b c]] apply/only :f reduce [1 #(unset) 3]) | [1 #(true) 3]
            (f: func [a /b c][reduce [a b c]] apply :f [1 false 3])    | [1 _ _]
            (f: func [a /b c][reduce [a b c]] apply :f [1 0 3])        | [1 #(true) 3]
            (apply :copy [[1 2 3] #(unset) 2])                         | [1 2]
            (apply :copy [[1 2 3] true 2])                             | [1 2]
            (apply/only :copy [[1 2 3] true 2])                        | [1 2]
            (apply/only :copy [[1 2 3] none 2])                        | [1 2]
            (apply/only :copy [[1 2 3] #(none) 2])                     | [1 2 3]
            (apply :trim ["  a  " true])                               | "a  "
            (apply :trim ["  a  " true none none none none])           | "a  "
            (apply :trim ["  a  " none true])                          | "  a"
            (apply/only :do [add] 1 2)                                 | 3
            (reduce [apply :do ['add] 1 2])                            | [3]
            (reduce [apply :do/next ['add 'r] 1 2])                    | [3]
            (o: object [f: func [x][x + 1]] apply/only :do [o/f] 5)    | 6
            """)
    void appliesTo(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("APPLY refuses what is not a function and arguments that are missing or wrong")
    @CsvSource(delimiter = '|', textBlock = """
            (apply 5 [1])                                              | [expect-arg apply]
            (apply 'add [1 2])                                         | [expect-arg apply]
            (apply none [])                                            | [expect-arg apply]
            (apply :add [])                                            | [expect-arg -apply-]
            (apply :add [1])                                           | [expect-arg -apply-]
            (apply/only :add [1 a])                                    | [expect-arg -apply-]
            (apply/only :do [:add 1 2])                                | [no-arg action!]
            (apply/only :do [add 1 2])                                 | [no-arg action!]
            (f: func [a [integer!]][a] apply :f ["a"])                 | [expect-arg -apply-]
            (f: func [a [integer!]][a] apply :f [])                    | [expect-arg -apply-]
            (apply/only :do [add 1])                                   | [no-arg action!]
            (apply :do ['add 1 2])                                     | [no-arg action!]
            (apply :do [quote :add 1 2])                               | [no-arg action!]
            (apply :do [:add] 1 2)                                     | [expect-arg -apply-]
            (f: func [x][apply :do [x]] f 'add 1 2)                    | [no-arg action!]
            """)
    void refusesToApply(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("DO of a tag or a ref returns it, and DO/NEXT of anything but a block leaves none")
    @CsvSource(delimiter = '|', textBlock = """
            (do/next [add 1 2 3] 'r)                                   | 3
            (do/next quote (add 1 2 3) 'r)                             | 3
            (do/next 5 'r)                                             | 5
            (do/next 'x 'r)                                            | #(unset)
            (do/next none 'r)                                          | _
            (do <a>)                                                   | <a>
            (do @a)                                                    | #(ref! "a")
            (r: 9 x: 5 reduce [do/next 'x 'r r])                       | [5 _]
            (r: 9 x: 5 reduce [do/next 5 'r r])                        | [5 _]
            (r: 9 x: 5 reduce [do/next quote :x 'r r])                 | [5 _]
            (r: 9 x: 5 reduce [do/next quote 'x 'r r])                 | [x _]
            (r: 9 b: [7] reduce [do/next 'b/1 'r r])                   | [7 _]
            (r: 9 b: [7] reduce [do/next quote b/1 'r r])              | [7 _]
            (r: 9 reduce [do/next "1 + 1 5" 'r r])                     | [2 #(block! [1 + 1 5] 4)]
            (r: 9 reduce [do/next "" 'r r])                            | [#(unset) []]
            (r: 9 reduce [do/next [] 'r r])                            | [#(unset) []]
            (r: 9 reduce [do/next <a> 'r r])                           | [<a> _]
            (r: 9 reduce [do/next @a 'r r])                            | [#(ref! "a") _]
            (r: 9 try [do/next make error! "x" 'r] r)                  | 9
            (r: 9 try [do/next quote x: 'r] r)                         | 9
            (r: 9 reduce [do/next :add 'r 1 2 r])                      | [3 _]
            (r: 9 reduce [do/next 'add 'r 1 2 r])                      | [3 _]
            (do/next <a> 'r)                                           | <a>
            (reduce [apply :do/next ['add 'r] 1 2])                    | [3]
            """)
    void doesAndSetsNext(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("DO/NEXT of a word whose function lacks its arguments is refused")
    @CsvSource(delimiter = '|', textBlock = """
            (do/next 'add 'r)                                          | [no-arg action!]
            (do/next :add 'r)                                          | [no-arg action!]
            (r: 9 do/next 'add 'r)                                     | [no-arg action!]
            """)
    void refusesToDo(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a vector refuses a percent wherever one is written")
    @CsvSource(delimiter = '|', textBlock = """
            (v: make vector! [u8! 5] v/1: 5%)                          | [invalid-arg 5.0000000000000003%]
            (v: make vector! [u8! 5] poke v 1 5%)                      | [invalid-arg 5.0000000000000003%]
            (v: make vector! [f32! 5] v/1: 5%)                         | [invalid-arg 5.0000000000000003%]
            (v: make vector! [f32! 5] poke v 1 5%)                     | [invalid-arg 5.0000000000000003%]
            (v: make vector! [i16! 5] change v 5%)                     | [invalid-arg 5.0000000000000003%]
            (v: make vector! [i16! 5] append v 5%)                     | [invalid-arg 5.0000000000000003%]
            (make vector! [i16! [5%]])                                 | [invalid-arg 5.0000000000000003%]
            (make vector! [f32! [5%]])                                 | [invalid-arg 5.0000000000000003%]
            (v: make vector! [1.5 5%] v)                               | [invalid-arg 5.0000000000000003%]
            (make vector! [5% 1])                                      | [bad-make-arg #(vector!)]
            (v: make vector! [u8! 3] insert v 5%)                      | [invalid-arg 5.0000000000000003%]
            (v: make vector! [u8! 3] insert v [1 5%])                  | [invalid-arg 5.0000000000000003%]
            (v: make vector! [u8! 3] append v [1 5%] v)                | [invalid-arg 5.0000000000000003%]
            (v: make vector! [u8! 3] change v [1 5%] v)                | [invalid-arg 5.0000000000000003%]
            (v: make vector! [u8! 3] set v 5%)                         | [expect-arg set]
            (v: make vector! [u8! 3] v + 5%)                           | [cannot-use add:]
            (find make vector! [f32! [1 2 3]] 5%)                      | [cannot-use find:]
            (find make vector! [f32! [1 2 3]] 200%)                    | [cannot-use find:]
            (make vector! [f32! 3 5%])                                 | [bad-make-arg #(vector!)]
            """)
    void refusesPercents(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
