package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WhatTraceShowsFromTheSourceTest {

    private static String outputOf(String source) {
        StringBuilder captured = new StringBuilder();
        Interpreter interpreter = AnInterpreter.createWithOutput(captured::append);
        interpreter.defineNewWordsIn(source);
        interpreter.run(source);
        return captured.toString();
    }

    @Nested
    @DisplayName("What a value's line shows")
    class ValueLines {

        @Test
        @DisplayName("a value is shown with its position, two places wide")
        void aValueWithItsPosition() {
            assertThat(outputOf("""
                    trace on 1 "two" [3] 4.5 5 6 7 8 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             3: 1
                             4: "two"
                             5: [3]
                             6: 4.5
                             7: 5
                             8: 6
                             9: 7
                            10: 8
                            11: trace : native! [mode /back /function]
                            12: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a word is shown with what it holds")
        void aWordWithItsValue() {
            assertThat(outputOf("""
                    a: 7 s: "text" b: [1 2] trace on a s b :b trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             9: a : 7
                            10: s : "text"
                            11: b : [1 2]
                            12: :b : [1 2]
                            13: trace : native! [mode /back /function]
                            14: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a word that is not looked up is shown alone")
        void aWordAlone() {
            assertThat(outputOf("""
                    trace on 'a a: 1 #issue trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             3: 'a
                             4: a:
                             5: 1
                             6: #issue
                             7: trace : native! [mode /back /function]
                             8: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a word holding a function is shown with the function's type and its words")
        void aWordHoldingAFunction() {
            assertThat(outputOf("""
                    f: func [a /only b][a] trace on :f :+ :print trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             7: :f : function! [a /only b]
                             8: :+ : op! [value1 value2]
                             9: :print : native! [value]
                            10: trace : native! [mode /back /function]
                            11: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a word holding an object, an error or a map: the first two are shown by type alone")
        void aWordHoldingAnObject() {
            assertThat(outputOf("""
                    o: object [a: 1] e: try [1 / 0] m: make map! [a 1] trace on o :e m trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                            13: o : object!
                            14: :e : error!
                            15: m : #[a: 1]
                            16: trace : native! [mode /back /function]
                            17: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("what is shown is cut at fifty bytes, its line breaks written as spaces")
        void aLongValue() {
            assertThat(outputOf("""
                    s: "aaaaaaaaaabbbbbbbbbbccccccccccddddddddddeeeeeeeeeeffffffffff" b: [1
                    2] trace on s b trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             7: s : {aaaaaaaaaabbbbbbbbbbccccccccccddddddddddeeeeeeeee
                             8: b : [1 2]
                             9: trace : native! [mode /back /function]
                            10: off : #(false)
                               --> trace
                            """);
        }
    }

    @Nested
    @DisplayName("What a call's lines show")
    class CallLines {

        @Test
        @DisplayName("a call is shown as it is made and with its result")
        void aCallAndItsResult() {
            assertThat(outputOf("""
                    f: func [x] [x * 2] trace on f 5 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             7: f : function! [x]
                             8: 5
                               --> f
                                1: x : 5
                                2: * : op! [value1 value2]
                                3: 2
                                  --> *
                                  <-- * == 10
                               <-- f == 10
                             9: trace : native! [mode /back /function]
                            10: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("the lines inside a call are set in by three spaces for each call that is open")
        void nestedCalls() {
            assertThat(outputOf("""
                    f: func [n] [either n > 0 [f n - 1] [n]] trace on f 1 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             7: f : function! [n]
                             8: 1
                               --> f
                                1: either : native! [condition true-branch false-branch /only]
                                2: n : 1
                                3: > : op! [value1 value2]
                                4: 0
                                  --> >
                                  <-- > == #(true)
                                5: [f n - 1]
                                6: [n]
                                  --> either
                                   1: f : function! [n]
                                   2: n : 1
                                   3: - : op! [value1 value2]
                                   4: 1
                                     --> -
                                     <-- - == 0
                                     --> f
                                      1: either : native! [condition true-branch false-branch /only]
                                      2: n : 0
                                      3: > : op! [value1 value2]
                                      4: 0
                                        --> >
                                        <-- > == #(false)
                                      5: [f n - 1]
                                      6: [n]
                                        --> either
                                         1: n : 0
                                        <-- either == 0
                                     <-- f == 0
                                  <-- either == 0
                               <-- f == 0
                             9: trace : native! [mode /back /function]
                            10: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("they are set in by thirty spaces at most")
        void deepCalls() {
            assertThat(outputOf("""
                    f: func [n] [if n > 0 [f n - 1]] trace/function on f 6 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> f 6
                                  --> > 6 0
                                  <-- > == #(true)
                                  --> if #(true) [f n - 1] .
                                     --> - 6 1
                                     <-- - == 5
                                     --> f 5
                                        --> > 5 0
                                        <-- > == #(true)
                                        --> if #(true) [f n - 1] .
                                           --> - 5 1
                                           <-- - == 4
                                           --> f 4
                                              --> > 4 0
                                              <-- > == #(true)
                                              --> if #(true) [f n - 1] .
                                                 --> - 4 1
                                                 <-- - == 3
                                                 --> f 3
                                                    --> > 3 0
                                                    <-- > == #(true)
                                                    --> if #(true) [f n - 1] .
                                                       --> - 3 1
                                                       <-- - == 2
                                                       --> f 2
                                                          --> > 2 0
                                                          <-- > == #(true)
                                                          --> if #(true) [f n - 1] .
                                                          --> - 2 1
                                                          <-- - == 1
                                                          --> f 1
                                                          --> > 1 0
                                                          <-- > == #(true)
                                                          --> if #(true) [f n - 1] .
                                                          --> - 1 1
                                                          <-- - == 0
                                                          --> f 0
                                                          --> > 0 0
                                                          <-- > == #(false)
                                                          --> if #(false) [f n - 1] .
                                                          <-- if == _
                                                          <-- f == _
                                                          <-- if == _
                                                          <-- f == _
                                                          <-- if == _
                                                       <-- f == _
                                                    <-- if == _
                                                 <-- f == _
                                              <-- if == _
                                           <-- f == _
                                        <-- if == _
                                     <-- f == _
                                  <-- if == _
                               <-- f == _
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("a paren sets nothing in")
        void aParen() {
            assertThat(outputOf("""
                    trace on (1 (2)) trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             3: (1 (2))
                             1: 1
                             2: (2)
                             1: 2
                             4: trace : native! [mode /back /function]
                             5: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a function given through a path is named by the path's first word")
        void aCallThroughAPath() {
            assertThat(outputOf("""
                    o: object [g: func [q][q]] trace on o/g 5 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             6: o/g
                             7: 5
                               --> g
                                1: q : 5
                               <-- g == 5
                             8: trace : native! [mode /back /function]
                             9: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a function value called by itself has no name")
        void aFunctionValue() {
            assertThat(outputOf("""
                    f: func [q][q] b: reduce [:f 5] trace on do b trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                            10: do : native! [value /args arg /next var]
                            11: b : [make function! [[q][q]] 5]
                               --> do
                                2: 5
                                  --> -unnamed-
                                   1: q : 5
                                  <-- -unnamed- == 5
                               <-- do == 5
                            12: trace : native! [mode /back /function]
                            13: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a result is cut at fifty bytes, and its white space is a single space")
        void aLongResult() {
            assertThat(outputOf("""
                    f: func [][[1
                    2 "a   b" aaaaaaaaaa bbbbbbbbbb cccccccccc dddddddddd]] trace on f trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             7: f : function! []
                               --> f
                                1: [1 2 "a   b" aaaaaaaaaa bbbbbbbbbb cccccccccc dddd
                               <-- f == [1 2 "a b" aaaaaaaaaa bbbbbbbbbb cccccccccc dddd...
                             8: trace : native! [mode /back /function]
                             9: off : #(false)
                               --> trace
                            """);
        }
    }

    @Nested
    @DisplayName("The level limits the nesting")
    class Level {

        @Test
        @DisplayName("one shows the block TRACE is called in and nothing inside a call")
        void levelOne() {
            assertThat(outputOf("""
                    f: func [x] [x * 2] trace 1 f 5 trace off
                    """))
                    .isEqualTo("""
                             7: f : function! [x]
                             8: 5
                             9: trace : native! [mode /back /function]
                            10: off : #(false)
                            """);
        }

        @Test
        @DisplayName("two also shows what the calls in that block do")
        void levelTwo() {
            assertThat(outputOf("""
                    f: func [x] [g x] g: func [x] [x * 2] trace 2 f 5 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                            11: f : function! [x]
                            12: 5
                               --> f
                                1: g : function! [x]
                                2: x : 5
                               <-- f == 10
                            13: trace : native! [mode /back /function]
                            14: off : #(false)
                               --> trace
                            """);
        }

        @Test
        @DisplayName("zero and a negative number show nothing")
        void levelZero() {
            assertThat(outputOf("""
                    f: func [x] [x * 2] trace 0 f 5 trace -1 f 5
                    """))
                    .isEmpty();
        }

        @Test
        @DisplayName("nothing is shown once the call TRACE was called in has ended")
        void theCallHasEnded() {
            assertThat(outputOf("""
                    t: func [] [trace on 1 none] t 2 trace off 3
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             3: 1
                             4: none : _
                            <-- t == _
                            --> trace
                            """);
        }
    }

    @Nested
    @DisplayName("/FUNCTION shows calls alone, with their arguments")
    class FunctionsOnly {

        @Test
        @DisplayName("values are not shown and each argument is")
        void arguments() {
            assertThat(outputOf("""
                    f: func [x y] [x] trace/function on 1 f 5 "b" trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> f 5 "b"
                               <-- f == 5
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("every word a function declares is counted, and one without a value is a dot")
        void everyWord() {
            assertThat(outputOf("""
                    f: func [x /b y z /c /local l][x] trace/function on f 1 f/b 1 2 3 f/c 1 f/c/b 1 2 3 trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> f 1 . . . . . .
                               <-- f == 1
                               --> f 1 #(true) 2 3 . . .
                               <-- f == 1
                               --> f 1 . . . #(true) . .
                               <-- f == 1
                               --> f 1 #(true) 2 3 #(true) . .
                               <-- f == 1
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("a first argument of none is written out")
        void firstArgumentNone() {
            assertThat(outputOf("""
                    f: func [x y][x] trace/function on f none none trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> f _ .
                               <-- f == _
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("an argument is cut at twenty bytes")
        void aLongArgument() {
            assertThat(outputOf("""
                    f: func [x][1] trace/function on f "aaaaaaaaaabbbbbbbbbbcccccccccc" f [1
                     2] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> f "aaaaaaaaaabbbbbbbbb...
                               <-- f == 1
                               --> f [1 2]
                               <-- f == 1
                               --> trace #(false) . .
                            """);
        }
    }

    @Nested
    @DisplayName("/BACK keeps the lines")
    class Backtrace {

        @Test
        @DisplayName("nothing is shown until it is asked for, and asking ends the trace")
        void askedFor() {
            assertThat(outputOf("""
                    f: func [x][x] trace/back on f 1 f 2 trace/back 5 f 3 trace/back 0
                    """))
                    .isEqualTo("""
                                1: x : 2
                               <-- f == 2
                            11: trace/back
                            12: 5
                               --> trace
                            """);
        }

        @Test
        @DisplayName("a kept trace is shown whole when more lines are asked for than there are")
        void moreThanThereAre() {
            assertThat(outputOf("""
                    trace/back on 1 trace/back 1000
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                             3: 1
                             4: trace/back
                             5: 1000
                               --> trace
                            """);
        }

        @Test
        @DisplayName("OFF drops what was kept")
        void offDropsIt() {
            assertThat(outputOf("""
                    trace/back on 1 trace/back off trace/back 5
                    """))
                    .isEqualTo("""
                            backtrace not enabled
                            """);
        }

        @Test
        @DisplayName("a plain TRACE drops what was kept too")
        void aPlainTraceDropsIt() {
            assertThat(outputOf("""
                    trace/back on 1 trace off trace/back 5
                    """))
                    .isEqualTo("""
                            backtrace not enabled
                            """);
        }
    }

    @Nested
    @DisplayName("PARSE shows each match it tries")
    class Parsing {

        @Test
        @DisplayName("a string's rule and what is left of the input")
        void aString() {
            assertThat(outputOf("""
                    trace/function on parse "abc" ["a" some [#"b" | "c"]] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> parse "abc" ["a" some [#"b" | "c... .
                               Parse match: "a"
                               Parse input: abc
                               Parse match: #"b"
                               Parse input: bc
                               Parse match: #"b"
                               Parse input: c
                               Parse match: "c"
                               Parse input: c
                               Parse match: #"b"
                               Parse input:\s
                               Parse match: "c"
                               Parse input:\s
                               <-- parse == #(true)
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("no more than sixty bytes of the input")
        void aLongString() {
            assertThat(outputOf("""
                    s: "aaaaaaaaaabbbbbbbbbbccccccccccddddddddddeeeeeeeeeeffffffffffgggggggggg" trace/function on parse s ["a" to end] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> parse "aaaaaaaaaabbbbbbbbb... ["a" to end] .
                               Parse match: "a"
                               Parse input: aaaaaaaaaabbbbbbbbbbccccccccccddddddddddeeeeeeeeeeffffffffff
                               <-- parse == #(true)
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("the end of a string is shown as nothing")
        void theEnd() {
            assertThat(outputOf("""
                    trace/function on parse "" ["a"] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> parse "" ["a"] .
                               Parse match: "a"
                               Parse input:\s
                               <-- parse == #(false)
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("commands such as SKIP and TO are not shown")
        void commands() {
            assertThat(outputOf("""
                    trace/function on parse "ab" [skip to "b" copy xyz skip] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> parse "ab" [skip to "b" copy xy... .
                               <-- parse == #(true)
                               --> trace #(false) . .
                            """);
        }
    }

    @Nested
    @DisplayName("An error is shown where it is raised")
    class Errors {

        @Test
        @DisplayName("by its type and its id")
        void anError() {
            assertThat(outputOf("""
                    trace/function on try [1 / 0] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> try [1 / 0] . . .
                                  --> / 1 0
                                  **: error : Math zero-divide
                               <-- try == make error! [code: 400 type: 'Math id: 'zero-divid...
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("one that DO raises too")
        void anErrorGivenToDo() {
            assertThat(outputOf("""
                    e: make error! "x" trace/function on try [do e] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> try [do e] . . .
                                  --> do make error! [code: 8... . . . .
                                  **: error : User message
                               <-- try == make error! [code: 800 type: 'User id: 'message ar...
                               --> trace #(false) . .
                            """);
        }

        @Test
        @DisplayName("PARSE shows an error a second time, since it raises it again")
        void anErrorInParse() {
            assertThat(outputOf("""
                    trace/function on try [parse [a] [(1 / 0)]] trace off
                    """))
                    .isEqualTo("""
                               <-- trace == #(unset)
                               --> try [parse [a] [(1 / 0)]... . . .
                                  --> parse [a] [(1 / 0)] .
                                     --> / 1 0
                                     **: error : Math zero-divide
                                  **: error : Math zero-divide
                               <-- try == make error! [code: 400 type: 'Math id: 'zero-divid...
                               --> trace #(false) . .
                            """);
        }
    }
}
