package dev.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheDistributionCarriesTheDevToolsEndToEndTest {

    private static final String LAST_LINE = "The app has ended. The next change starts it again.";

    private final Path installed = Path.of(System.getProperty("jebol.installedTools"));
    private final Path libraries = installed.resolve("lib");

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

    @Test
    @DisplayName("JEBOL's own distribution is in it whole, with the dev tools' jars beside JEBOL's")
    void carriesJebolAndTheTools() throws IOException {
        assertThat(installed.resolve("bin/jebol")).isRegularFile();
        assertThat(installed.resolve("docs/index.html")).isRegularFile();
        assertThat(installed.resolve("extensions/jebol-sqlite")).doesNotExist();
        assertThat(installed.resolve("extensions/jebol-brotli")).isDirectory();
        try (Stream<Path> jars = Files.list(libraries)) {
            assertThat(jars.map(jar -> jar.getFileName().toString().replaceAll("-[0-9.]+\\.jar", "")))
                    .containsExactlyInAnyOrder("jebol-core", "jebol-full", "jebol-dev", "jebol-devtools", "jebol-devtools-app");
        }
    }

    @Test
    @DisplayName("the editors' files are in the distribution, VS Code's as the one file it installs")
    void carriesTheEditorsFiles() throws IOException {
        Path editors = libraries.resolveSibling("editors");

        assertThat(editors.resolve("intellij-debugger/template.json")).isRegularFile();
        assertThat(editors.resolve("intellij-debugger/launch.json")).isRegularFile();
        assertThat(editors.resolve("intellij-debugger/attach.json")).isRegularFile();
        assertThat(editors.resolve("Rebol.tmbundle/Syntaxes/Rebol.tmLanguage")).isRegularFile();
        assertThat(editors.resolve("vscode-jebol")).doesNotExist();
        Map<String, String> extension = readVsCodeExtension(editors);
        assertThat(extension).containsOnlyKeys("extension.vsixmanifest", "[Content_Types].xml",
                "extension/package.json", "extension/extension.js", "extension/language-configuration.json",
                "extension/LICENSE", "extension/icon.png", "extension/syntaxes/Rebol.tmLanguage");
        assertThat(extension.get("extension/package.json")).contains("""
                "icon": "icon.png",""");
        assertThat(extension.get("extension.vsixmanifest")).contains("""
                Type="Microsoft.VisualStudio.Services.Icons.Default" Path="extension/icon.png" Addressable""");
        assertThat(extension.get("[Content_Types].xml")).contains("""
                Extension=".png" ContentType""");
        String version = findDevJar().getFileName().toString().replaceAll("jebol-dev-|\\.jar", "");
        assertThat(extension.get("extension/package.json")).contains("""
                "version": "%s",""".formatted(version));
        assertThat(extension.get("extension.vsixmanifest")).contains("""
                Version="%s" Publisher""".formatted(version));
    }

    private static Map<String, String> readVsCodeExtension(Path editors) throws IOException {
        Map<String, String> files = new HashMap<>();
        try (Stream<Path> made = Files.list(editors)) {
            Path packed = made.filter(file -> file.toString().endsWith(".vsix")).findFirst().orElseThrow();
            try (ZipFile zip = new ZipFile(packed.toFile())) {
                for (ZipEntry entry : zip.stream().filter(Predicate.not(ZipEntry::isDirectory)).toList()) {
                    try (InputStream contents = zip.getInputStream(entry)) {
                        files.put(entry.getName(), new String(contents.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
        return files;
    }
}
