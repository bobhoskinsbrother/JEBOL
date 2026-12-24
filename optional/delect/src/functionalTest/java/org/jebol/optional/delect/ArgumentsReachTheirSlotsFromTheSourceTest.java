package org.jebol.optional.delect;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("DELECT places, repeats, looks up and refuses arguments as R3 does")
class ArgumentsReachTheirSlotsFromTheSourceTest {

    private static final String SETUP = """
            d: context [
                default: [tuple!]
                pen: [tuple! integer! decimal!]
                line: [* pair! open closed]
            ]
            q: 3
            c: context [a: 5 f: does [6] k: context [q: 9]]
            o: copy [z]
            """;

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(SETUP + source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("each argument goes to the first free slot of its type, and an argument no slot takes ends the command")
    @CsvSource(delimiter = '|', textBlock = """
            r: delect d [pen 5 1.2.3] o                              | [4 [pen 1.2.3 5 _]]
            r: delect d [pen 1.5 7] o                                | [4 [pen _ 1 7.0]]
            r: delect d [pen 5 6 7] o                                | [4 [pen _ 5 6.0]]
            r: delect d [pen 5 "a" 1.2.3 pen 2] o                    | [3 [pen _ 5 _]]
            r: delect d [pen 5 none 1.2.3] o                         | [5 [pen 1.2.3 5 _]]
            r: delect d [pen "a"] o                                  | [2 [pen _ _ _]]
            r: delect d [pen 50% 1] o                                | [2 [pen _ _ _]]
            r: delect d [pen no-such-word] o                         | [2 [pen _ _ _]]
            r: delect d [pen] o                                      | [2 [pen _ _ _]]
            r: delect d [1.2.3 pen 5] o                              | [2 [default 1.2.3]]
            r: delect d [#(none) pen 5] o                            | [2 [default]]
            r: delect d [pen 5 1.2.3] tail o                         | [3 [pen _ 5 _ _]]
            r: delect d next [9 pen 5 pen 6] o                       | [4 [pen _ 5 _]]
            r: delect d [] o                                         | [_ [z]]
            """)
    void placesArguments(String source, String expected) {
        assertThat(answerTo(source + " reduce [if r [index? r] o]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a repeated type takes every value of its type, and a keyword is taken only in its place")
    @CsvSource(delimiter = '|', textBlock = """
            r: delect d [line 1x1 2x2 closed] o                      | [4 [line 1x1 2x2]]
            r: delect d [line 1x1 open 2x2 closed] o                 | [3 [line 1x1]]
            r: delect d [line open 1x1 2x2] o                        | [2 [line]]
            r: delect d [line] o                                     | [2 [line _ _]]
            d: make d [open: none closed: none] r: delect d [line 1x1 2x2 open] o | [5 [line 1x1 2x2 open]]
            d: make d [open: none closed: none] r: delect d [line open 1x1 2x2] o | [3 [line open]]
            d: make d [open: none closed: none] r: delect d [line closed open] o | [3 [line _ closed]]
            d/line: [* * integer!] r: delect d [line 1 2] o          | [4 [line 1 2]]
            d/line: [* integer! any-string! pair!] r: delect d [line 5 6 1x1 7 "a"] o | [7 [line 5 6 7 1x1 "a"]]
            d/line: [any-string! integer! pair!] r: delect d [line "a" 5 "b"] o | [4 [line "a" 5 _]]
            d/line: reduce [integer! any-string! pair!] r: delect d [line 5 6 1x1] o | [3 [line 5 _ _]]
            """)
    void repeatsAndKeywords(String source, String expected) {
        assertThat(answerTo(source + " reduce [if r [index? r] o]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("with /all every command is read into one block, and after a lit-word command the later ones are lit-words too")
    @CsvSource(delimiter = '|', textBlock = """
            r: delect/all d [pen 5 pen 1.2.3 line 1x1] o             | [7 [pen _ 5 _ pen 1.2.3 line 1x1]]
            r: delect/all d [1.2.3 pen 5] o                          | [4 [default 1.2.3 pen _ 5]]
            r: delect/all d [pen 5 'pen 6 pen 7] o                   | [7 [pen _ 5 _ 'pen _ 6 'pen _ 7]]
            r: delect/all d [] o                                     | [_ [z]]
            """)
    void readsWholeBlock(String source, String expected) {
        assertThat(answerTo(source + " reduce [if r [index? r] o]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("/in looks a word up in the objects first, a word or a path may name an object there, and what is not an object is passed over")
    @CsvSource(delimiter = '|', textBlock = """
            r: delect d [pen q] o                                    | [3 [pen _ 3 _]]
            r: delect d [pen c/a] o                                  | [3 [pen _ 5 _]]
            r: delect d [pen (2 + 5)] o                              | [3 [pen _ 7 _]]
            r: delect/in d [pen q] o reduce [context [q: 5]]         | [3 [pen _ 5 _]]
            r: delect/in d [pen q] o [c c/k]                         | [3 [pen _ 9 _]]
            r: delect/in d [pen q] o [c 5 "a"]                       | [3 [pen _ 3 _]]
            """)
    void looksArgumentsUp(String source, String expected) {
        assertThat(answerTo(source + " reduce [if r [index? r] o]")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what cannot be read is refused by the block standing where it stopped, and a mistake in a paren or a path by its own error")
    @CsvSource(delimiter = '|', textBlock = """
            delect d ["a" pen 5] o                                   | [invalid-arg ["a" pen 5]]
            delect/all d [pen 5 "a" pen 6] o                         | [invalid-arg #(block! [pen 5 "a" pen 6] 3)]
            delect/all d [pen 5 pen "a" 1.2.3] o                     | [invalid-arg #(block! [pen 5 pen "a" 1.2.3] 4)]
            delect d [pen c/f] o                                     | [invalid-arg #(block! [pen c/f] 2)]
            delect d [pen c/b] o                                     | [invalid-path c/b]
            delect d [pen (1 / 0)] o                                 | [zero-divide _]
            d/default: 5 delect d [1.2.3] o                          | [invalid-arg [1.2.3]]
            d/pen: [5 integer!] delect d [pen 1] o                   | [invalid-arg #(block! [pen 1] 2)]
            d/pen: [*] delect d [pen 1] o                            | [invalid-arg #(block! [pen 1] 2)]
            delect context [] [pen 5] o                              | [invalid-arg [pen 5]]
            """)
    void refuses(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]")).isEqualTo(expected);
    }

    @Test
    @DisplayName("the command written into the answer is a word of the dialect")
    void bindsCommandToDialect() {
        assertThat(answerTo("delect d ['pen 5] o same? d context? first o")).isEqualTo("#(true)");
    }
}
