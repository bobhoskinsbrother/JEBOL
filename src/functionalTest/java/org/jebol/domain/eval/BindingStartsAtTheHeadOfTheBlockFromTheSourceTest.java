package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BindingStartsAtTheHeadOfTheBlockFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    private static String refusalOf(String source) {
        return answerTo("e: try [" + source + "] reduce [e/id e/arg1]");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("BIND, IN and WITH bind the whole of the block they are given")
    @CsvSource(delimiter = '|', textBlock = """
            c: 9 b: next [c c [c]] bind b context [c: 5] reduce head b        | [5 5 [c]]
            c: 9 b: next [c c [c]] bind/only b context [c: 5] reduce head b   | [5 5 [c]]
            c: 9 b: next [c c [c]] index? bind b context [c: 5]               | 2
            c: 9 b: next [c c [c]] in context [c: 5] b reduce head b          | [5 5 [c]]
            c: 9 b: next [c c] with context [c: 5] b reduce head b            | [5 5]
            c: 9 b: next [d c] o: context [c: 5] bind/new b o words-of o      | [c d]
            c: 9 b: next [d: c] o: context [c: 5] bind/set b o words-of o     | [c d]
            """)
    void bindsFromTheHead(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a copy is made and bound from the position on")
    @CsvSource(delimiter = '|', textBlock = """
            c: 9 b: next [d c] o: context [c: 5] bind/new/copy b o words-of o | [c]
            c: 9 b: next [d c] mold/all bind/copy b context [c: 5]            | "[c]"
            """)
    void copiesFromThePosition(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a block inside is bound from its own position by them, and from its head by a function")
    @CsvSource(delimiter = '|', textBlock = """
            c: 9 b: compose/only [(next [c c])] in context [c: 5] b reduce head b/1            | [9 5]
            c: 9 b: compose/only [(next [c c])] foreach c [5] [reduce head b/1]                | [9 9]
            c: 9 f: func [c] compose/only [reduce head (next [c c 1])] f 5                     | [5 5 1]
            c: 9 f: func [/local c] compose/only [c: 5 reduce head (next [c c 1])] f           | [5 5 1]
            c: 9 f: closure [c] compose/only [reduce head (next [c c 1])] f 5                  | [5 5 1]
            """)
    void bindsBlocksInside(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("IN binds the blocks inside where they are, so one held elsewhere is bound too")
    @CsvSource(delimiter = '|', textBlock = """
            c: 9 b: [c [c]] n: b/2 in context [c: 5] b append n 1 b           | [c [c 1]]
            c: 9 b: [c [c]] n: b/2 in context [c: 5] b reduce n               | [5]
            """)
    void bindsInPlace(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused with {1}")
    @DisplayName("a date refuses a number past 32 bits before it refuses the operation")
    @CsvSource(delimiter = '|', textBlock = """
            8-Nov-2013 or 2147483648                | [out-of-range 2147483648]
            8-Nov-2013 and 2147483648               | [out-of-range 2147483648]
            8-Nov-2013 xor 2147483648               | [out-of-range 2147483648]
            8-Nov-2013 * 2147483648                 | [out-of-range 2147483648]
            8-Nov-2013 / 2147483648                 | [out-of-range 2147483648]
            8-Nov-2013 ** 2147483648                | [out-of-range 2147483648]
            8-Nov-2013 * 2                          | [cannot-use multiply:]
            8-Nov-2013 or 1                         | [cannot-use or~:]
            """)
    void refusesTheNumberFirst(String source, String expected) {
        assertThat(refusalOf(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} names {1}")
    @DisplayName("a path cut short is named without the quote or colon before it")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            load {'a/"x"}   | ["path" "a/"]
            load {:a/"x"}   | ["path" "a/"]
            load {a/"x"}    | ["path" "a/"]
            load {'a//b}    | ["path" "a/"]
            load {:a/}      | ["path" "a/"]
            """)
    void namesThePathCutShort(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/arg1 e/arg2]")).isEqualTo(expected);
    }
}
