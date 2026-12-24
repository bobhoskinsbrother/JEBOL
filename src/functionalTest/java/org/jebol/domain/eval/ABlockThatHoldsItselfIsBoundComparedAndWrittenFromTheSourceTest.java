package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ABlockThatHoldsItselfIsBoundComparedAndWrittenFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("binding, comparing, converting and writing stop where the block meets itself")
    @CsvSource(delimiter = '|', textBlock = """
            b: copy [a] append/only b b b = b                          | #(true)
            b: copy [a] append/only b b b < b                          | #(false)
            b: copy [a] append/only b b index? find/only b b           | 2
            b: copy [a] append/only b b select b b                     | _
            b: copy [a] append/only b b length? unique b               | 2
            b: copy [a] append/only b b length? union b b              | 2
            b: copy [a] append/only b b length? to paren! b            | 2
            b: copy [a] append/only b b length? to hash! b             | 2
            b: copy [a] append/only b b o: context [a: 5] bind b o get b/1 | 5
            b: copy [a] append/only b b append b 'c o: context [] bind/new b o words-of o | [a c]
            b: copy [a] append/only b b mold b                         | "[a [...]]"
            b: copy [a] append/only b b mold/only b                    | "a [...]"
            b: copy [a] append/only b b mold/all next b                | "#(block! [a [...]] 2)"
            h: make hash! [a] append/only h h mold/all h               | "#(hash! [a #(hash! [...])])"
            h: make hash! [a] append/only h h mold h                   | "make hash! [a make hash! [...]]"
            h: make hash! [a] append/only h h mold/all next h          | "#(hash! [#(hash! [...])] 2)"
            m: #[a 1] m/b: m m = m                                     | #(true)
            b: reduce [1.#NaN] b = b                                   | #(true)
            b: reduce [1.#NaN] b = copy b                              | #(true)
            """)
    void endsAtItself(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
