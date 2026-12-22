package org.jebol.optional.ciphers;

import org.jebol.application.LetsGoOfHeldFiles;
import org.jebol.application.RebolBugsTranscript;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(LetsGoOfHeldFiles.class)
class CipherProbesAgreeWithRebolsBulkTest {

    @Test
    @DisplayName("the nineteen CCM and ChaCha20-Poly1305 probes answer what a real 3.22.5 answers")
    void answersWhatRebolAnswers(@TempDir Path root) throws IOException {
        Map<String, String> recorded = keepCiphers(RebolBugsTranscript.recordedOnRebol());

        assertThat(recorded).hasSize(19);
        assertThat(keepCiphers(RebolBugsTranscript.printedHere(root))).isEqualTo(recorded);
    }

    private static Map<String, String> keepCiphers(Map<String, String> answers) {
        Map<String, String> kept = new TreeMap<>(answers);
        kept.keySet().removeIf(label -> !RebolBugsTranscript.needsCiphersPart(label));
        return kept;
    }
}
