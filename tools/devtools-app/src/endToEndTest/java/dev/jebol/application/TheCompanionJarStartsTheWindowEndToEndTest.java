package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;

@Timeout(90)
class TheCompanionJarStartsTheWindowEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Pattern ADDRESS = Pattern.compile("http://[^ ]+");

    @TempDir
    Path scratch;

    private Path copyJar(String property, String name) throws IOException {
        return Files.copy(Path.of(System.getProperty(property)), scratch.resolve(name));
    }

    private ProcessBuilder startCompanion(String... arguments) throws IOException {
        Path temporary = Files.createDirectories(scratch.resolve("temporary"));
        List<String> command = new ArrayList<>(List.of(JAVA, "-Djava.awt.headless=true",
                "-Djava.io.tmpdir=" + temporary, "-jar", copyJar("jebol.devtoolsAppJar", "jebol-devtools-app.jar").toString()));
        command.addAll(List.of(arguments));
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.toFile()).redirectErrorStream(true);
        for (String home : List.of("HOME", "XDG_DATA_HOME", "APPDATA")) {
            starting.environment().put(home, Files.createDirectories(scratch.resolve("home")).toString());
        }
        return starting;
    }

    private static String readAddress(BufferedReader said) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            lines.add(line);
            Matcher address = ADDRESS.matcher(line);
            if (address.find()) {
                return address.group();
            }
        }
        throw new AssertionError("it ended without an address, having said " + lines);
    }

    private static ProcessHandle windowOf(Process companion) {
        return companion.children()
                .filter(child -> child.info().command().map(Path::of).map(Path::getFileName).map(Path::toString)
                        .filter(name -> name.startsWith("java")).isPresent())
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("with jebol-devtools.jar beside it, it starts the window's app, and ends with it, leaving no file behind")
    void startsTheWindowAndEndsWithIt() throws Exception {
        copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Process companion = startCompanion("--screen=web").start();
        try (BufferedReader said = companion.inputReader(StandardCharsets.UTF_8)) {
            String address = readAddress(said);

            HttpResponse<String> page = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create(address)).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(page.statusCode()).isEqualTo(200);

            windowOf(companion).destroy();
            companion.waitFor();
            try (Stream<Path> left = Files.list(scratch.resolve("temporary"))) {
                assertThat(left.map(Path::getFileName).map(Path::toString))
                        .noneMatch(name -> name.startsWith("jebol-devtools-app"));
            }
        } finally {
            companion.descendants().forEach(ProcessHandle::destroy);
            companion.destroy();
            companion.waitFor();
        }
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows ends a program outright, with no word to it first")
    @DisplayName("told to end, it ends the window's app first")
    void endsTheWindowWhenToldToEnd() throws Exception {
        copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Process companion = startCompanion("--screen=web").start();
        try (BufferedReader said = companion.inputReader(StandardCharsets.UTF_8)) {
            readAddress(said);
            ProcessHandle window = windowOf(companion);

            companion.destroy();
            companion.waitFor();

            assertThat(window.isAlive()).isFalse();
        } finally {
            companion.descendants().forEach(ProcessHandle::destroy);
            companion.destroy();
            companion.waitFor();
        }
    }

    @Test
    @DisplayName("without it, it says which jar must be beside it")
    void saysWhatIsMissing() throws Exception {
        Process alone = startCompanion().start();

        String said = new String(alone.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(alone.waitFor()).isEqualTo(1);
        assertThat(said).contains("runs with jebol-devtools.jar beside it").doesNotContain("Exception");
    }
}
