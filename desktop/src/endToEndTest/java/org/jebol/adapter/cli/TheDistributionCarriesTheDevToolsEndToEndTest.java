package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheDistributionCarriesTheDevToolsEndToEndTest {

    private static final String LAST_LINE = "The app has ended. The next change starts it again.";

    private final Path libraries =
            Path.of(System.getProperty("jebol.installedLauncher")).getParent().getParent().resolve("lib");

    @TempDir
    Path directory;

    private Path findDevJar() throws IOException {
        try (Stream<Path> jars = Files.list(libraries)) {
            return jars.filter(jar -> jar.getFileName().toString().startsWith("jebol-dev-")).findFirst().orElseThrow();
        }
    }

    @Test
    @DisplayName("jebol-dev.jar is beside jebol-full.jar in the distribution, and runs a script from there")
    void runsAScript() throws Exception {
        Path script = Files.writeString(directory.resolve("main.reb"), "Rebol []\nprint {run by the dev tools}\n");
        Process running = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", findDevJar().toString(), "-q", script.toString())
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
        try (BufferedReader said = running.inputReader(StandardCharsets.UTF_8)) {
            List<String> lines = new ArrayList<>();
            while (lines.isEmpty() || !lines.getLast().equals(LAST_LINE)) {
                lines.add(Objects.requireNonNull(said.readLine(), () -> "it ended after saying " + lines));
            }

            assertThat(lines).contains("run by the dev tools");
        } finally {
            running.destroy();
            running.waitFor();
        }
    }
}
