package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AGobUnderAPointIsFoundLastFirstFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("MAP-GOB-OFFSET finds the gob under a point, the last one first")
    @CsvSource(delimiter = '|', textBlock = """
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset g 15x15 reduce [same? r/1 k r/2] | [#(true) 5x5]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset g 5x5 reduce [same? r/1 g r/2] | [#(true) 5x5]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset g 30x30 reduce [same? r/1 g r/2] | [#(true) 30x30]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset g 29.5x29.5 reduce [same? r/1 k r/2] | [#(true) 19.5x19.5]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset g 10x10 reduce [same? r/1 k r/2] | [#(true) 0x0]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset g -1x-1 reduce [same? r/1 g r/2] | [#(true) -1x-1]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] append g j: make gob! [offset: 15x15 size: 20x20] r: map-gob-offset g 16x16 reduce [same? r/1 j same? r/1 k r/2] | [#(true) #(false) 1x1]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] append k j: make gob! [offset: 5x5 size: 5x5] r: map-gob-offset g 16x16 reduce [same? r/1 j r/2] | [#(true) 1x1]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] append k j: make gob! [offset: 30x30 size: 5x5] r: map-gob-offset g 41x41 reduce [same? r/1 g r/2] | [#(true) 41x41]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset/reverse k 5x5 reduce [same? r/1 g r/2] | [#(true) 15x15]
            g: make gob! [size: 100x100] append g k: make gob! [offset: 10x10 size: 20x20] append k j: make gob! [offset: 5x5 size: 5x5] r: map-gob-offset/reverse j 1x1 reduce [same? r/1 g r/2] | [#(true) 16x16]
            g: make gob! [size: 100x100 offset: 7x7] r: map-gob-offset/reverse g 1x1 reduce [same? r/1 g r/2] | [#(true) 1x1]
            g: make gob! [size: 100x100 offset: 7x7 flags: [window]] append g k: make gob! [offset: 10x10 size: 20x20] r: map-gob-offset/reverse k 1x1 reduce [same? r/1 g r/2] | [#(true) 11x11]
            g: make gob! [size: 100x100 flags: [window]] h: make gob! [size: 200x200] append h g append g k: make gob! [offset: 10x10] r: map-gob-offset/reverse k 1x1 reduce [same? r/1 g r/2] | [#(false) 11x11]
            g: make gob! [] map-gob-offset g 1x1                       | [#(gob! [offset: 0x0 size: 100x100]) 1x1]
            g: make gob! [] r: map-gob-offset g 1x1 type? r            | #(block!)
            g: make gob! [] r: map-gob-offset g 1x1 length? r          | 2
            g: make gob! [] append g k: make gob! [offset: 0x0 size: 0x0] r: map-gob-offset g 0x0 same? r/1 g | #(true)
            g: make gob! [] append g reduce [a: make gob! [size: 5x5] b: make gob! [size: 5x5]] g: next g r: map-gob-offset g 1x1 reduce [same? r/1 b] | [#(true)]
            g: make gob! [] append g reduce [a: make gob! [size: 5x5] b: make gob! [size: 5x5]] g: tail g r: map-gob-offset g 1x1 reduce [same? r/1 b] | [#(true)]
            g: make gob! [] append g k: make gob! [offset: -5x-5 size: 10x10] r: map-gob-offset g -1x-1 reduce [same? r/1 k r/2] | [#(true) 4x4]
            g: make gob! [] append g k: make gob! [offset: 0.5x0.5 size: 10x10] r: map-gob-offset g 1x1 r/2 | 0.5x0.5
            """)
    void mapsOffsets(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
