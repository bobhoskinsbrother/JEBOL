package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it answers as R3's Core product does, and the Android app carries the Bulk ciphers beside the core")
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
