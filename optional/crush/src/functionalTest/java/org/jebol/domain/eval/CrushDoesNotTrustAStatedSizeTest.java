package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CrushDoesNotTrustAStatedSizeTest {

    private static String run(String source) {
        return Molder.moldFlat(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "a size field of {0}")
    @ValueSource(strings = {"14000000", "00000010", "FFFFFF7F", "00000080", "FFFFFFFF"})
    @DisplayName("data that ends before the size it states is refused")
    void refusesDataShorterThanItsStatedSize(String size) {
        assertThat(run("""
                sound: compress "some text some text" 'crush
                select try [decompress head change copy sound #{%s} 'crush] 'id"""
                .replace("%s", size))).isEqualTo("bad-press");
    }

    @Test
    @DisplayName("the part asked for is read whatever size is stated")
    void readsThePartAskedFor() {
        assertThat(run("""
                sound: compress "some text some text" 'crush
                to string! decompress/size head change copy sound #{FFFFFFFF} 'crush 9"""))
                .isEqualTo("""
                        "some text"\
                        """);
    }

    @Test
    @DisplayName("a run far longer than its data comes back whole")
    void readsALongRun() {
        assertThat(run("""
                long: append/dup make binary! 3000000 #{41} 3000000
                long = decompress compress long 'crush 'crush""")).isEqualTo("#(true)");
    }
}
