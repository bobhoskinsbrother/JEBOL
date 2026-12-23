package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class LzmaDoesNotTrustAStatedSizeTest {

    private static String run(String source) {
        return Molder.moldFlat(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "a length of {0}")
    @ValueSource(strings = {"40000000", "FFFFFF00", "FFFFFF3F", "FFFFFF7F", "FFFFFFFF"})
    @DisplayName("data that ends before the length it states is refused")
    void refusesDataShorterThanItsStatedLength(String length) {
        assertThat(run("""
                sound: compress "some text some text" 'lzma
                select try [decompress head change skip tail copy sound -4 #{%s} 'lzma] 'id"""
                .replace("%s", length))).isEqualTo("bad-press");
    }

    @Test
    @DisplayName("a run far longer than its data comes back whole")
    void readsALongRun() {
        assertThat(run("""
                long: append/dup make binary! 3000000 #{41} 3000000
                long = decompress compress long 'lzma 'lzma""")).isEqualTo("#(true)");
    }
}
