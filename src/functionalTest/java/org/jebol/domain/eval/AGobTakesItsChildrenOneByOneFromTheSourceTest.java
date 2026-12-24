package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AGobTakesItsChildrenOneByOneFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("children are moved in one by one, and a copy of a gob keeps its fields")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [] a: make gob! [] append g [a] same? a/parent g | #(true)
            g: make gob! [] a: make gob! [] g/pane: [a] length? g      | 1
            g: make gob! [] a: make gob! [] try [append g reduce [a 5]] reduce [length? g a/parent] | [0 _]
            h: make gob! [] g: make gob! [] a: make gob! [] append h a try [append g reduce [a 5]] reduce [length? h a/parent] | [0 _]
            g: make gob! [] a: make gob! [] b: make gob! [] append g reduce [a b] insert next g reduce [a b] length? g | 2
            g: make gob! [] a: make gob! [] b: make gob! [] append g reduce [a b] insert at g 3 b reduce [length? g same? g/1 a] | [2 #(true)]
            g: make gob! [] a: make gob! [] b: make gob! [] append g reduce [a b] insert at g 3 a reduce [length? g same? g/1 b] | [2 #(true)]
            g: make gob! [] a: make gob! [] b: make gob! [] append g reduce [a b] append g a reduce [length? g same? g/1 b] | [2 #(true)]
            g: make gob! [] a: make gob! [] b: make gob! [] append g reduce [a b] change g b reduce [length? g same? g/1 b] | [2 #(true)]
            g: make gob! [] a: make gob! [] b: make gob! [] c: make gob! [] append g reduce [a b] insert g reduce [b c] reduce [length? g same? g/1 b same? g/2 c same? g/3 a] | [3 #(true) #(true) #(true)]
            a: make gob! [] g: make gob! [] append g a g/pane: none reduce [same? a/parent g length? g] | [#(true) 0]
            a: make gob! [] b: make gob! [] g: make gob! [] append g a g/pane: b reduce [same? a/parent g same? b/parent g length? g] | [#(true) #(true) 1]
            g: make gob! [] a: make gob! [] append g a try [g/pane: 5] length? g | 0
            g: make gob! [size: 5x5 offset: 2x2 alpha: 7 text: "x"] h: make g [size: 1x1 text: none] reduce [h/size h/offset h/alpha h/text] | [1x1 2x2 7 _]
            g: make gob! [size: 5x5 offset: 2x2 alpha: 7 text: "x" flags: [modal]] h: make g 7x7 reduce [h/size h/offset h/alpha h/text h/flags] | [7x7 2x2 7 "x" [modal]]
            g: make gob! [size: 5x5] a: make gob! [] append g a h: make g [] reduce [length? h h/parent] | [0 _]
            g: make gob! [] g/flags: ['resize popup :modal hidden:] g/flags | [popup]
            g: make gob! [] g/flags: 'resize g/flags: 'popup g/flags   | [resize popup]
            g: make gob! [] g/flags: quote (resize) g/flags            | []
            """)
    void takesChildren(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what is no gob is refused")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [] foo: 5 append g [foo]                      | [invalid-arg 5]
            g: make gob! [] append g [5]                               | [invalid-arg 5]
            g: make gob! [] a: make gob! [] append g reduce [a a]      | [not-open _]
            g: make gob! [] insert g 'a                                | [expect-val #(gob!)]
            g: make gob! [] change g 5                                 | [expect-val #(gob!)]
            a: make gob! [] g: make gob! [] g/pane: first [(a)]        | [bad-path-set g/pane:]
            g: make gob! [] g/pane: 5                                  | [bad-path-set g/pane:]
            g: make gob! [] g/size: quote (5)                          | [bad-path-set g/size:]
            g: make gob! [] g/alpha: "a"                               | [out-of-range "a"]
            g: make gob! [size: 5x5] make g none                       | [bad-make-arg #(gob!)]
            make gob! quote (size: 1x1)                                | [bad-make-arg #(gob!)]
            make gob! [size: 1x1 offset:]                              | [need-value offset:]
            make gob! [size: 1x1 5]                                    | [expect-val #(set-word!)]
            """)
    void refusesOther(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
