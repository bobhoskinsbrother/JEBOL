package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatFirstPlusTakesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("FIRST+ steps a locked word too, and answers for a set of characters")
    @CsvSource(delimiter = '|', textBlock = """
            b: make bitset! #{40} first+ b                             | #(true)
            b: make bitset! #{20} first+ b                             | #(false)
            b: make bitset! [not 1] first+ b                           | #(false)
            b: make bitset! #{} first+ b                               | #(false)
            held: [1 2] protect 'held first+ held                      | 1
            held-too: [1 2] protect 'held-too first+ held-too first+ held-too | 2
            v: make vector! [i32! [1 2 3]] first+ v first+ v           | 2
            g: make gob! [] append g reduce [make gob! [size: 1x1] make gob! [size: 2x2]] first+ g index? g | 2
            b: [1 2] f: func [/local x] [x: b first+ x x] f            | #(block! [1 2] 2)
            """)
    void takes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("FIRST+ takes a series and not a hash")
    @CsvSource(delimiter = '|', textBlock = """
            h: make hash! [1 2] first+ h                               | [invalid-arg h]
            m: make map! [a 1] first+ m                                | [invalid-arg m]
            d: 1-Jan-2020 first+ d                                     | [invalid-arg d]
            t: 1.2.3 first+ t                                          | [invalid-arg t]
            """)
    void refuses(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
