package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AColourWithoutAFourthPartMakesAGobOpaqueFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("MOLD shows a gob's alpha unless its colour made it opaque, and other content brings it back")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [color: 1.2.3] g/alpha: 5 g                   | #(gob! [offset: 0x0 size: 100x100 color: 1.2.3.255])
            g: make gob! [color: 1.2.3.4] g/alpha: 5 g                 | #(gob! [offset: 0x0 size: 100x100 alpha: 250 color: 1.2.3.4])
            g: make gob! [] g/alpha: 5 g/color: 1.2.3 g                | #(gob! [offset: 0x0 size: 100x100 color: 1.2.3.255])
            g: make gob! [] g/alpha: 5 g/color: 1.2.3.9 g              | #(gob! [offset: 0x0 size: 100x100 alpha: 250 color: 1.2.3.9])
            g: make gob! [] g/alpha: 5 g/color: 1.2.3 g/color: none g  | #(gob! [offset: 0x0 size: 100x100 alpha: 250])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/alpha             | 5
            g: make gob! [color: 1.2.3] g/alpha: 5 g/draw: [a] g       | #(gob! [offset: 0x0 size: 100x100 alpha: 250 draw: [a]])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/text: "a" g       | #(gob! [offset: 0x0 size: 100x100 alpha: 250 text: "a"])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/text: [a] g       | #(gob! [offset: 0x0 size: 100x100 alpha: 250 text: [a]])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/effect: [a] g     | #(gob! [offset: 0x0 size: 100x100 alpha: 250 effect: [a]])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/image: make image! 1x1 g | #(gob! [offset: 0x0 size: 1x1 alpha: 250 image: #(image! 1x1 #{FFFFFF})])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/text: none g      | #(gob! [offset: 0x0 size: 100x100 alpha: 250])
            g: make gob! [color: 1.2.3] g/alpha: 5 g/pane: none g      | #(gob! [offset: 0x0 size: 100x100 color: 1.2.3.255])
            g: make gob! [color: 1.2.3] g/alpha: 5 h: make g [] h      | #(gob! [offset: 0x0 size: 100x100 color: 1.2.3.255])
            """)
    void molds(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
