package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CryptPortAgreesWithRebolsCoreTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"which-ciphers", "which-curves", "settings-changed-mid-stream", "writes-reads-and-tags",
            "finishing-after-another-mode"})
    @DisplayName("every line the script prints is the line R3's Core product printed")
    void printsWhatRebolsCorePrinted(String script) {
        assertThat(CryptTranscript.printedHere(script))
                .isEqualTo(CryptTranscript.recordedOnRebolsCore(script));
    }
}
