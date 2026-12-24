package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BindAddsWordsAsItWalksFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("BIND goes into paths and maps and binds a word from where it is added, and COLLECT-WORDS goes into blocks and parens alone")
    @CsvSource(delimiter = '|', textBlock = """
            o: context [] bind/new [a/b] o words-of o                  | [a b]
            o: context [] bind/new [a/(b)/:c/1 [d/e]] o words-of o     | [a b c d e]
            o: context [] bind/new [x: a/b: 'c/d :e/f] o words-of o    | [x a b c d e f]
            o: context [] bind/set [x: a/b: 'c/d y: [z:]] o words-of o | [x y z]
            o: context [] bind/new/set [a: b c/d] o words-of o         | [a b c d]
            o: context [] bind/set/only [a: b c/d [e:]] o words-of o   | [a]
            o: context [] bind/new/only [x a/b [c]] o words-of o       | [x]
            o: context [] bind/new reduce [make map! [a b c [d]]] o words-of o | [a b c d]
            o: context [] bind/set reduce [make map! [a: b c [d:]]] o words-of o | [a c d]
            o: context [a: 5] m: make map! [k a k2 [a]] bind reduce [m] o reduce [get m/k get m/k2/1] | [5 5]
            o: context [a: 1] m: make map! [a 2] bind reduce [m] o same? o context? first words-of m | #(true)
            a: 3 o: context [] b: bind/set [a a: a] o same? o context? last b | #(true)
            a: 3 o: context [] b: bind/set [a a: a] o same? o context? first b | #(false)
            collect-words/deep [a/b [c d/e] (f)]                       | [c f]
            collect-words/deep/set [a: b/c: [d: e]]                    | [a d]
            b: copy [k] append/only b to hash! [c] collect-words/deep b | [k]
            """)
    void walks(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
