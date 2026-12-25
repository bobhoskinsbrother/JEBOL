package org.jebol.dev;

import org.jebol.debug.dap.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptIsRunWithOnlyWhatItIsGivenTest {

    private static final int SECONDS = 20;

    @TempDir
    Path scratch;

    private Path folder;

    @BeforeEach
    void putFilesInAndBesideTheFolder() throws IOException {
        folder = Files.createDirectory(scratch.resolve("given"));
        Files.writeString(folder.resolve("inside.txt"), "inside");
        Files.writeString(scratch.resolve("outside.txt"), "outside");
    }

    private Message run(String source, String... given) throws IOException {
        return run(source, SECONDS, given);
    }

    private Message run(String source, int seconds, String... given) throws IOException {
        Message asked = Message.empty().with("source", source).with("name", "asked.reb")
                .with("folder", folder.toString()).with("seconds", seconds).with("given", List.of(given));
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        ConfinedScript.answer(new ByteArrayInputStream(asked.write().getBytes(StandardCharsets.UTF_8)), answer);
        return Message.read(answer.toString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("a script's value and what it printed are told, and that it asked for nothing")
    void tellsWhatAScriptDid() throws IOException {
        Message told = run("Rebol [] print {it's here} 1 + 2");

        assertThat(told.text("ended")).contains("PRODUCED_VALUE");
        assertThat(told.text("printed")).contains("it's here\n");
        assertThat(told.text("value")).contains("3");
        assertThat(told.texts("refused")).isEmpty();
        assertThat(told.texts("used")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"read %inside.txt", "write %new.txt {a}", "now", "call {echo a}", "get-env {PATH}",
            "read tcp://127.0.0.1:1", "read clipboard://"})
    @DisplayName("given nothing, a script is refused every service")
    void givesNothingByItself(String source) throws IOException {
        Message told = run(source);

        assertThat(told.text("ended")).contains("RAISED");
        assertThat(told.text("value").orElseThrow()).contains("not granted");
        assertThat(told.texts("refused")).isNotEmpty();
    }

    @Test
    @DisplayName("every service a script asked for is told, one it was given apart from those it was refused")
    void tellsEveryServiceAskedFor() throws IOException {
        Message told = run("try [read %inside.txt] now try [call {echo a}] try [read clipboard://] {done}", "clock");

        assertThat(told.text("value")).contains("""
                "done"
                """.strip());
        assertThat(told.texts("used")).containsExactly("clock");
        assertThat(told.texts("refused")).containsExactly("files", "processes", "clipboard");
    }

    @Test
    @DisplayName("given read, a script reads its folder, writes nothing and gets to nothing outside it")
    void readsOnlyItsFolder() throws IOException {
        assertThat(run("read/string %inside.txt", "read").text("value").orElseThrow()).contains("inside");
        assertThat(run("read/string %../outside.txt", "read").text("ended")).contains("RAISED");
        assertThat(run("write %inside.txt {changed}", "read").text("ended")).contains("RAISED");
        assertThat(run("delete %inside.txt", "read").text("ended")).contains("RAISED");
        assertThat(folder.resolve("inside.txt")).hasContent("inside");
    }

    @Test
    @DisplayName("given write, a script writes in its folder and gets to nothing outside it")
    void writesOnlyInItsFolder() throws IOException {
        assertThat(run("write %new.txt {written} read/string %new.txt", "write").text("value").orElseThrow())
                .contains("written");
        run("write %../outside.txt {changed}", "write");

        assertThat(folder.resolve("new.txt")).hasContent("written");
        assertThat(scratch.resolve("outside.txt")).hasContent("outside");
    }

    @Test
    @DisplayName("given network, a script connects to a server")
    void connectsWhereItIsGivenTheNetwork() throws IOException {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Message told = run("port: open tcp://127.0.0.1:" + server.getLocalPort() + " close port {connected}",
                    "network");

            assertThat(told.text("value").orElseThrow()).contains("connected");
            assertThat(told.texts("used")).contains("network");
        }
    }

    @Test
    @DisplayName("a script that does not end is stopped, and what it printed is told")
    void stopsWhatDoesNotEnd() throws IOException {
        Message told = run("print {begun} forever []", 1);

        assertThat(told.text("ended")).contains("TIMED_OUT");
        assertThat(told.text("printed")).contains("begun\n");
    }

    @Test
    @DisplayName("of a script that prints without end only the beginning is kept, and that is told")
    void keepsOnlySoMuchOfWhatIsPrinted() throws IOException {
        Message told = run("loop 100000 [print {a line that is printed over and over}]");

        assertThat(told.text("printed").orElseThrow()).hasSize(ConfinedScript.MOST_PRINTED);
        assertThat(told.isSet("cut")).isTrue();
    }

    @Test
    @DisplayName("a script cannot allow itself more with SECURE")
    void isNotWidenedBySecure() throws IOException {
        assertThat(run("secure none read %inside.txt").text("value").orElseThrow()).contains("not granted");
    }

    @Test
    @DisplayName("something that cannot be given is refused before the script runs")
    void refusesToGiveWhatItCannot() throws IOException {
        Message told = run("print {ran}", "processes");

        assertThat(told.text("failed").orElseThrow()).contains("processes", "read, write, clock, network");
        assertThat(told.text("printed")).isEmpty();
    }
}
