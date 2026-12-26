package dev.jebol.dev;

import dev.jebol.debug.dap.AnEditor;
import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.OnEachTarget.elsewhere;
import static dev.jebol.testing.OnEachTarget.expected;
import static dev.jebol.testing.OnEachTarget.on;
import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;

@Timeout(120)
class AnOpenAppLeavesANoteOfItsPortEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String DEV_JAR = System.getProperty("jebol.devJar");

    @TempDir
    Path directory;

    private Path app;
    private Path note;
    private Process session;
    private BufferedReader said;

    @BeforeEach
    void writeApp() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        note = directory.resolve("run").resolve("open.json");
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                print {hi}
                forever [wait 1]
                """);
    }

    @AfterEach
    void stop() throws InterruptedException {
        if (session != null) {
            session.destroyForcibly().waitFor();
        }
    }

    private void start(String... more) throws IOException {
        List<String> command = Stream.of(
                Stream.of(JAVA, "-jar", DEV_JAR, "--debug-port", "0", "--note", note.toString()),
                Stream.of(more), Stream.of("-q", app.toString())).flatMap(each -> each).toList();
        session = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        said = session.inputReader(StandardCharsets.UTF_8);
    }

    private int awaitDebugging() throws IOException {
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            if (line.startsWith("Debugging at ")) {
                return Integer.parseInt(line.substring(line.lastIndexOf(':') + 1, line.length() - 1));
            }
        }
        throw new AssertionError("the dev tools ended before they opened the port");
    }

    private Message readNote() throws IOException {
        return Message.read(Files.readString(note));
    }

    private static AnEditor connect(Socket connection) throws IOException {
        AnEditor editor = new AnEditor(connection.getInputStream(), connection.getOutputStream());
        editor.initialize();
        editor.attach();
        return editor;
    }

    @Test
    @DisplayName("while an app is open its port, its process and where it runs are in the note, which goes when it is ended")
    void notesItsPort() throws Exception {
        start();

        int port = awaitDebugging();

        assertThat(said.readLine()).isEqualTo("hi");
        assertThat(readNote().number("port")).hasValue(port);
        assertThat(readNote().number("process")).hasValue((int) session.pid());
        assertThat(readNote().text("place")).contains("here");
        session.destroy();
        session.waitFor();
        assertThat(Files.exists(note)).isEqualTo(expected(on(DESKTOP_WINDOWS, true), elsewhere(false)));
    }

    @Test
    @DisplayName("what an app prints in its terminal is told to those who joined it too")
    void printsToBoth() throws Exception {
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                input
                print {é}
                wait none
                """);
        start();
        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), awaitDebugging())) {
            AnEditor editor = connect(connection);
            editor.checkFiles();
            editor.ask("configurationDone");

            try (Writer typed = session.outputWriter(StandardCharsets.UTF_8)) {
                typed.write("go\n");
            }

            assertThat(editor.awaitPrinted("\n").replace("\r", "")).isEqualTo("é\n");
            assertThat(said.readLine()).isEqualTo("é");
        }
    }

    @Test
    @DisplayName("an app that waits for its editor is not noted before that one is ready, so nobody else begins it")
    void isNotedOnceItBegins() throws Exception {
        start("--with-editor");
        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), awaitDebugging())) {
            AnEditor editor = connect(connection);
            editor.checkFiles();
            assertThat(note).doesNotExist();

            editor.ask("configurationDone");

            assertThat(editor.awaitRunBegan()).isEqualTo(1);
            assertThat(note).exists();
        }
        assertThat(session.waitFor()).isZero();
        assertThat(note).doesNotExist();
    }

    @Test
    @DisplayName("an app that ends leaves the note of another that was opened after it")
    void leavesTheNoteOfAnother() throws Exception {
        start();
        awaitDebugging();
        said.readLine();
        Files.writeString(note, """
                {"port":1,"process":2,"place":"here"}""");

        session.destroy();
        session.waitFor();

        assertThat(readNote().number("port")).hasValue(1);
    }
}
