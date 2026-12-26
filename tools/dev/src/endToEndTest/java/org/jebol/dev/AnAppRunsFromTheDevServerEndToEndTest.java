package org.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AnAppRunsFromTheDevServerEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path DEV_JAR = Path.of(System.getProperty("jebol.devJar"));
    private static final Path FULL_JAR = Path.of(System.getProperty("jebol.fullJar"));

    @TempDir
    Path directory;

    private final List<Process> started = new ArrayList<>();
    private Path app;
    private Path elsewhere;

    private record Ended(int status, String printed) {
    }

    @BeforeEach
    void writeApp() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        elsewhere = Files.createDirectories(directory.resolve("elsewhere"));
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                do %part.reb
                print read/string %words.txt
                write %saved.txt {mine}
                """);
        Files.writeString(app.resolve("part.reb"), "Rebol []\nprint {the first part}\n");
        Files.writeString(app.resolve("words.txt"), "words");
    }

    @AfterEach
    void stopWhatWasStarted() throws InterruptedException {
        for (Process each : started) {
            each.destroyForcibly().waitFor();
        }
    }

    private Process start(Path jar, String... arguments) throws IOException {
        List<String> command = Stream.concat(Stream.of(JAVA, "-jar", jar.toString()), Stream.of(arguments)).toList();
        Process process = new ProcessBuilder(command).directory(elsewhere.toFile()).redirectErrorStream(true).start();
        started.add(process);
        process.getOutputStream().close();
        return process;
    }

    private Ended runToEnd(Path jar, String... arguments) throws Exception {
        Process running = start(jar, arguments);
        String printed = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), printed);
    }

    @Test
    @DisplayName("an app runs from the url it prints, and each file of it that changes is named")
    void runsAnApp() throws Exception {
        BufferedReader said = start(DEV_JAR, "--serve", app.toString()).inputReader(StandardCharsets.UTF_8);
        assertThat(said.readLine()).contains(app.toString());
        String url = said.readLine();
        assertThat(url).startsWith("http://127.0.0.1:").endsWith("/main.reb");

        assertThat(runToEnd(FULL_JAR, "-qs", url)).isEqualTo(new Ended(0, lines("the first part", "words")));
        assertThat(elsewhere.resolve("saved.txt")).hasContent("mine");
        assertThat(app.resolve("saved.txt")).doesNotExist();

        Files.writeString(app.resolve("part.reb"), "Rebol []\nprint {the second part}\n");
        assertThat(said.readLine()).isEqualTo("changed: part.reb");
        assertThat(runToEnd(FULL_JAR, "-qs", url)).isEqualTo(new Ended(0, lines("the second part", "words")));
    }

    private static String lines(String... printed) {
        return String.join("\n", printed) + "\n";
    }

    @Test
    @DisplayName("a command that names nothing to serve is refused, saying why, with exit status 2")
    void refusesNothingToServe() throws Exception {
        assertThat(runToEnd(DEV_JAR)).isEqualTo(new Ended(2, DevCommand.USAGE + System.lineSeparator()));

        Ended gone = runToEnd(DEV_JAR, directory.resolve("gone").toString());
        assertThat(gone.status()).isEqualTo(2);
        assertThat(gone.printed()).contains("gone");
    }

    @Test
    @DisplayName("a port that is taken is refused by its number, with exit status 2")
    void refusesATakenPort() throws Exception {
        try (DevServer first = DevServer.serve(app, 0)) {
            String port = first.address().replaceAll(".*:(\\d+)/", "$1");

            assertThat(runToEnd(DEV_JAR, "--port", port, app.toString()))
                    .isEqualTo(new Ended(2, "port " + port + " is taken" + System.lineSeparator()));
        }
    }

    @Test
    @DisplayName("without jebol-full.jar beside it, it says what is missing")
    void saysWhatIsMissing() throws Exception {
        Path alone = Files.copy(DEV_JAR, directory.resolve("jebol-dev.jar"));

        Ended ended = runToEnd(alone, app.toString());

        assertThat(ended.status()).isNotZero();
        assertThat(ended.printed()).contains("jebol-full.jar").doesNotContain("Exception");
    }
}
