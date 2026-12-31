package dev.jebol.adapter.web;

import dev.jebol.domain.host.ColourScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class APageSaysWhetherItIsDarkTest {

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"1, DARK", "0, LIGHT"})
    @DisplayName("a page's measurement says whether its system is dark")
    void readsTheScheme(int dark, ColourScheme expected) {
        PageEvent said = new PageEvent("""
                {"type":"measure","wide":800,"high":600,"dark":%d}""".formatted(dark));

        assertThat(said.isWholeMeasurement()).isTrue();
        assertThat(said.readColourScheme()).isEqualTo(expected);
    }

    @Test
    @DisplayName("a measurement that does not say is light")
    void sayingNothingIsLight() {
        assertThat(new PageEvent("""
                {"type":"measure","wide":800,"high":600}""").readColourScheme()).isEqualTo(ColourScheme.LIGHT);
    }
}
