package org.jebol.optional.pngfilter;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WhatFilterAndUnfilterDeclareTest {

    private static String answerTo(String source) {
        return Molder.moldFlat(AnInterpreter.create().run(source).value());
    }

    private static String errorIdOf(String source) {
        return answerTo("select try [" + source + "] 'id");
    }

    private static String firstArgumentOf(String source) {
        return answerTo("select try [" + source + "] 'arg1");
    }

    @Test
    @DisplayName("each answers to its Rebol name with the refinements Rebol declares")
    void declaresItsNameAndRefinements() {
        assertThat(new FilterNative().nativeName()).isEqualTo("filter");
        assertThat(new FilterNative().refinementsDeclaredApart()).isEqualTo(Set.of("skip"));
        assertThat(new UnfilterNative().nativeName()).isEqualTo("unfilter");
        assertThat(new UnfilterNative().refinementsDeclaredApart()).isEqualTo(Set.of("as", "skip"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            filter #{0102030405060708} 4 1                  | #{0101010105010101}
            filter #{0102030405060708} 4 'sub               | #{0101010105010101}
            filter #{0102030405060708} 4 'up                | #{0102030404040404}
            filter #{0102030405060708} 4 'average           | #{0102020305030303}
            filter #{0102030405060708} 4 'paeth             | #{0101010104010101}
            filter #{0102030405060708} 4 5                  | #{0101010104010101}
            filter #{0102030405060708} 4 0                  | #{0000000000000000}
            filter #{0102030405060708} 4 -1                 | #{0000000000000000}
            filter/skip #{0102030405060708} 4 1 2           | #{0102020205060202}
            filter #{0102030405060708} 4.5 1                | #{0101010105010101}
            filter #{0102030405060708} 2.9 1                | #{0101030105010701}
            filter #{01020304050607080910} 4 1              | #{01010101050101010000}
            filter #{0102030405060708FF} 4 0                | #{000000000000000000}
            unfilter #{01010101010101010101} 4              | #{0102030401020304}
            unfilter #{01010101010101010101FFFF} 4          | #{01020304010203040000}
            unfilter #{000102030405060708} 4                | #{0000000000000000}
            unfilter/as #{0101010101010101} 4 'sub          | #{0102030401020304}
            unfilter/as #{0101010101010101} 4 2             | #{0101010102020202}
            unfilter/as #{0101010101010101} 4 9             | #{0102030402030405}
            unfilter/as #{0102030405060708} 4 0             | #{0000000000000000}
            unfilter/as #{01010101010101010101FF} 4 1       | #{0102030401020304000000}
            unfilter/as/skip #{0101010101010101} 4 'sub 2   | #{0101020201010202}
            """)
    void answersWhatRebolAnswers(String source, String wanted) {
        assertThat(answerTo(source)).isEqualTo(wanted);
    }

    @ParameterizedTest(name = "{0} is refused with {1}, naming {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            filter #{0102030405060708} 4 'nope              | invalid-arg | nope
            filter #{0102030405060708} 4 'none              | invalid-arg | none
            filter #{0102030405060708} 1 1                  | invalid-arg | 1
            filter #{0102030405060708} 0 1                  | invalid-arg | 0
            filter #{0102030405060708} 1.9 1                | invalid-arg | 1.9
            filter #{0102030405060708} 9 1                  | invalid-arg | 9
            filter/skip #{0102030405060708} 4 1 5           | invalid-arg | 5
            filter/skip #{0102030405060708} 4 1 0           | invalid-arg | 0
            unfilter #{0101} 4                              | invalid-arg | 4
            unfilter/as #{0102030405060708} 1 1             | invalid-arg | 1
            unfilter/as #{0102030405060708} 4 'none         | invalid-arg | none
            """)
    void refusesWhatRebolRefuses(String source, String id, String firstArgument) {
        assertThat(errorIdOf(source)).isEqualTo(id);
        assertThat(firstArgumentOf(source)).isEqualTo(firstArgument);
    }
}
