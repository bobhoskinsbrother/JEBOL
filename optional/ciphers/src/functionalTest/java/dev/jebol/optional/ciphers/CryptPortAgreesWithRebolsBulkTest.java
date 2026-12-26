package dev.jebol.optional.ciphers;

import dev.jebol.application.CryptTranscript;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CryptPortAgreesWithRebolsBulkTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"which-ciphers", "settings-changed-mid-stream", "writes-reads-and-tags",
            "finishing-after-another-mode"})
    @DisplayName("every line the script prints is the line R3's Bulk product printed")
    void printsWhatRebolsBulkPrinted(String script) {
        assertThat(CryptTranscript.printedHere(script))
                .isEqualTo(CryptTranscript.recordedOnRebolsBulk(script));
    }
}
