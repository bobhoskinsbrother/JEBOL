package dev.jebol.optional.curves;

import dev.jebol.application.CryptTranscript;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CurvesAgreeWithRebolsBulkTest {

    @Test
    @DisplayName("every line the script prints is the line R3's Bulk product printed")
    void printsWhatRebolsBulkPrinted() {
        assertThat(CryptTranscript.printedHere("which-curves"))
                .isEqualTo(CryptTranscript.recordedOnRebolsBulk("which-curves"));
    }
}
