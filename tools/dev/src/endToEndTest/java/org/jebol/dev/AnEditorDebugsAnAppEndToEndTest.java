package org.jebol.dev;

import org.jebol.debug.dap.AnEditor;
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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AnEditorDebugsAnAppEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String DEV_JAR = System.getProperty("jebol.devJar");
    private static final String GREETING_LINES = """
            Rebol []
            count: 0
            print [{ready} count]
            while [line: input] [
                if line = {quit} [quit/return 3]
                count: count + 1
                print [{hello} count line]
            ]
            """;
    private static final int LINE_THAT_COUNTS = 6;

    @TempDir
    Path directory;

    private final List<Socket> connections = new ArrayList<>();
    private Path app;
    private String main;
    private Process session;
    private BufferedReader said;
    private Writer typed;
    private int port;

    @BeforeEach
    void writeApp() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        main = save("main.reb", GREETING_LINES);
    }

    @AfterEach
    void stop() throws IOException, InterruptedException {
        for (Socket connection : connections) {
            connection.close();
        }
        if (session != null) {
            session.destroyForcibly().waitFor();
        }
    }

    private String save(String name, String contents) throws IOException {
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        return Files.move(beside, app.resolve(name),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE).toString();
    }

    private Process start(String... arguments) throws IOException {
        List<String> command = Stream.concat(Stream.of(JAVA, "-jar", DEV_JAR), Stream.of(arguments)).toList();
        session = new ProcessBuilder(command).directory(directory.toFile()).start();
        return session;
    }

    private void startOnAPort(String... more) throws IOException {
        start(Stream.of(Stream.of("--debug-port", "0"), Stream.of(more), Stream.of("-q", app.toString()))
                .flatMap(Function.identity()).toArray(String[]::new));
        said = session.inputReader(StandardCharsets.UTF_8);
        typed = session.outputWriter(StandardCharsets.UTF_8);
        assertThat(said.readLine()).startsWith("Serving ");
        assertThat(said.readLine()).startsWith("http://127.0.0.1:");
        String debugging = said.readLine();
        assertThat(debugging).matches("Debugging at 127\\.0\\.0\\.1:\\d+\\.");
        port = Integer.parseInt(debugging.substring(debugging.lastIndexOf(':') + 1, debugging.length() - 1));
    }

    private AnEditor connect() throws IOException {
        Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port);
        connections.add(connection);
        return new AnEditor(connection.getInputStream(), connection.getOutputStream());
    }

    private AnEditor attach(int breakpoint) throws IOException {
        AnEditor editor = connect();
        editor.initialize();
        editor.attach();
        assertThat(editor.setBreakpoints(main, breakpoint)).isEqualTo(String.valueOf(breakpoint));
        editor.ask("configurationDone");
        return editor;
    }

    private void type(String line) throws IOException {
        typed.write(line + "\n");
        typed.flush();
    }

    private void assertSaid(String... lines) throws IOException {
        for (String line : lines) {
            assertThat(said.readLine()).isEqualTo(line);
        }
    }

    @Test
    @DisplayName("an app running in its terminal is stopped, looked into, changed and let go on through the port")
    void debugsAnAppInItsTerminal() throws Exception {
        startOnAPort();
        assertSaid("ready 0");
        AnEditor editor = attach(LINE_THAT_COUNTS);

        type("one");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:6");
        assertThat(editor.evaluate("line")).isEqualTo("""
                "one"
                """.strip());
        editor.evaluate("count: 40");
        editor.ask("next");
        assertThat(editor.awaitStop()).isEqualTo("step main.reb:7");
        editor.ask("continue");
        assertSaid("hello 41 one");

        type("quit");
        assertSaid("The app quit with status 3. The next change starts it again.");
        save("main.reb", GREETING_LINES.replace("count: 0", "count: 10"));
        assertSaid("changed: main.reb", "ready 10");
        type("two");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:6");

        session.destroy();
        editor.awaitConnectionEnded();
    }

    @Test
    @DisplayName("an app saved while it is stopped starts afresh and stops at the same breakpoint")
    void startsAfreshWhileStopped() throws Exception {
        startOnAPort();
        assertSaid("ready 0");
        AnEditor editor = attach(LINE_THAT_COUNTS);
        type("one");
        editor.awaitStop();

        save("main.reb", GREETING_LINES.replace("count: 0", "count: 10"));

        editor.awaitWentOn();
        assertSaid("changed: main.reb", "ready 10");
        type("two");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:6");
        assertThat(editor.evaluate("count")).isEqualTo("10");
    }

    @Test
    @DisplayName("an editor that asks as soon as a file is saved is told of the run that has it, and never of the one before")
    void saysWhichRunHasTheFiles() throws Exception {
        startOnAPort();
        assertSaid("ready 0");
        AnEditor editor = attach(LINE_THAT_COUNTS);
        assertThat(editor.checkFiles()).isEqualTo("run 1");

        for (int run = 2; run < 8; run++) {
            save("main.reb", GREETING_LINES.replace("count: 0", "count: " + run));
            assertThat(editor.checkFiles()).isEqualTo("run " + run);
            assertThat(editor.awaitRunBegan()).isEqualTo(run);
            assertSaid("changed: main.reb", "ready " + run);
        }

        save("main.reb", GREETING_LINES + "]");
        assertThat(editor.checkFiles()).startsWith("run 7\nmain.reb does not load:\n").contains("Syntax");
        save("main.reb", "Rebol [] quit/return 3");
        assertThat(editor.checkFiles()).startsWith("run 8");
        assertThat(editor.awaitRunBegan()).isEqualTo(8);
        assertThat(editor.awaitMoved()).isEqualTo("first to nowhere");
        assertThat(editor.awaitRunEnded()).isEqualTo("The app quit with status 3.");
        assertThat(editor.checkFiles()).isEqualTo("run 8: The app quit with status 3.");
    }

    @Test
    @DisplayName("an app run with its editor starts when the editor is ready, prints to it before each stop, and ends with it")
    void runsWithItsEditor() throws Exception {
        save("main.reb", """
                Rebol []
                print {first}
                call/wait/shell {echo called}
                print {last}
                wait none
                """);
        startOnAPort("--with-editor");
        AnEditor editor = connect();
        editor.initialize();
        editor.attach();
        editor.setBreakpoints(main, 2, 4);
        assertThat(editor.checkFiles()).isEqualTo("run 1");
        assertThat(editor.takePrinted()).isEmpty();
        editor.ask("configurationDone");

        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");
        assertThat(editor.takePrinted()).isEmpty();
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:4");
        assertThat(editor.takePrinted().replace("\r", "")).isEqualTo("first\ncalled\n");
        editor.ask("continue");
        editor.awaitRunWaits();
        assertThat(editor.takePrinted().replace("\r", "")).isEqualTo("last\n");
        editor.ask("pause");
        assertThat(editor.awaitStop()).isEqualTo("pause main.reb:5");
        editor.vanish();

        assertThat(session.waitFor()).isZero();
    }

    @Test
    @DisplayName("an app its editor leaves runs on for the next one")
    void runsOnForTheNextEditor() throws Exception {
        startOnAPort();
        assertSaid("ready 0");
        AnEditor first = attach(LINE_THAT_COUNTS);
        type("one");
        first.awaitStop();

        first.leave(false);
        assertSaid("hello 1 one");
        AnEditor next = attach(LINE_THAT_COUNTS);
        type("two");

        assertThat(next.awaitStop()).isEqualTo("breakpoint main.reb:6");
        next.vanish();
        assertSaid("hello 2 two");
    }

    @Test
    @DisplayName("two are connected at once: the app stops for both, and stays stopped for one when the other leaves")
    void servesTwoAtOnce() throws Exception {
        startOnAPort();
        assertSaid("ready 0");
        AnEditor window = attach(LINE_THAT_COUNTS);
        AnEditor model = connect();
        model.initialize();
        model.attach();
        model.ask("configurationDone");
        type("one");

        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:6");
        assertThat(model.awaitStop()).isEqualTo("breakpoint main.reb:6");
        window.leave(false);
        window.awaitConnectionEnded();
        assertThat(model.describeCalls()).isEqualTo("main.reb:6");
        model.ask("continue");
        assertSaid("hello 1 one");
        type("two");
        assertSaid("hello 2 two");
    }

    @Test
    @DisplayName("what an app prints goes to all who follow it, and an app that ends with its editor ends with the last")
    void endsWithTheLastEditor() throws Exception {
        save("main.reb", """
                Rebol []
                print {hi}
                wait none
                """);
        startOnAPort("--with-editor");
        AnEditor window = connect();
        AnEditor model = connect();
        for (AnEditor each : List.of(window, model)) {
            each.initialize();
            each.attach();
            each.checkFiles();
        }
        window.ask("configurationDone");
        model.ask("configurationDone");

        for (AnEditor each : List.of(window, model)) {
            assertThat(each.awaitRunBegan()).isEqualTo(1);
            assertThat(each.awaitPrinted("\n").replace("\r", "")).isEqualTo("hi\n");
        }
        window.vanish();
        model.ask("pause");
        assertThat(model.awaitStop()).isEqualTo("pause main.reb:3");
        model.vanish();

        assertThat(session.waitFor()).isZero();
    }

    @Test
    @DisplayName("an editor starts the dev tools itself, and what the app prints comes to it as the app's")
    void isStartedByAnEditor() throws Exception {
        save("main.reb", """
                Rebol []
                print {é}
                call/wait/shell {echo called}
                quit/return 4
                """);
        Process started = start("--debug");
        AnEditor editor = new AnEditor(started.getInputStream(), started.getOutputStream());
        editor.initialize();
        editor.launch("main.reb", app.toString());
        assertThat(editor.setBreakpoints(main, 3)).isEqualTo("3");
        editor.ask("configurationDone");

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
        editor.ask("continue");
        assertThat(editor.awaitEnd()).isEqualTo(4);
        assertThat(editor.awaitPrinted("called").replace("\r", "")).isEqualTo("é\ncalled\n");
        editor.leave(true);

        assertThat(started.waitFor()).isZero();
        assertThat(started.errorReader().readLine()).isNull();
    }

    @Test
    @DisplayName("an editor that goes away without a word takes the app it started with it")
    void endsWithTheEditorThatStartedIt() throws Exception {
        save("main.reb", """
                Rebol []
                print {begun}
                forever [wait 1]
                """);
        Process started = start("--debug");
        AnEditor editor = new AnEditor(started.getInputStream(), started.getOutputStream());
        editor.initialize();
        editor.launch("main.reb", app.toString());
        editor.ask("configurationDone");
        editor.awaitPrinted("begun");

        editor.vanish();

        assertThat(started.waitFor()).isZero();
    }
}
