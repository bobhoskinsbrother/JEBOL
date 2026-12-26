package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheDevtoolsJarSaysWhichReleaseItIsEndToEndTest {

    @TempDir
    Path scratch;

    @ParameterizedTest
    @ValueSource(strings = {"version", "--version"})
    @DisplayName("the jar says its own release, and the Rebol it is a port of")
    void saysItsRelease(String asked) throws IOException, InterruptedException {
        Process said = new ProcessBuilder(TheDevtoolsJar.aloneIn(scratch.resolve("jar")).commandFor(asked))
                .redirectErrorStream(true).start();
        String answer = new String(said.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();

        assertThat(said.waitFor()).isZero();
        assertThat(answer).matches("JEBOL 3\\.22\\.5\\.[1-9][0-9]*, a port of Rebol 3\\.22\\.5");
    }
}
