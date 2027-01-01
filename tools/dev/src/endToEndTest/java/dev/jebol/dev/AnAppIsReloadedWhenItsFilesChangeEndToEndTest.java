package dev.jebol.dev;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AnAppIsReloadedWhenItsFilesChangeEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String DEV_JAR = System.getProperty("jebol.devJar");
    private static final String COUNTING_LINES = """
            Rebol []
            do %part.reb
            count: 0
            print [greeting count]
            while [line: input] [
                if line = {save} [write %saved.txt now/precise]
                if line = {fail} [1 / 0]
                if line = {quit} [quit/return 3]
                count: count + 1
                print [greeting count line]
            ]
            """;

    @TempDir
    Path directory;

    private final List<ProcessHandle> programs = new ArrayList<>();
    private Path app;
    private Path elsewhere;
    private Process session;
    private BufferedReader said;
    private Writer typed;

    @BeforeEach
    void writeApp() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        elsewhere = Files.createDirectories(directory.resolve("elsewhere"));
        save("main.reb", COUNTING_LINES);
        greetWith("hello");
    }

    @AfterEach
    void stop() {
        List<ProcessHandle> started = Stream.concat(Stream.ofNullable(session).map(Process::toHandle),
                programs.stream()).toList();
        List<CompletableFuture<ProcessHandle>> ends = started.stream().map(ProcessHandle::onExit).toList();
        started.forEach(ProcessHandle::destroyForcibly);
        ends.forEach(end -> end.orTimeout(20, TimeUnit.SECONDS).join());
    }

    private void save(String name, String contents) throws IOException {
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, app.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void greetWith(String greeting) throws IOException {
        save("part.reb", "Rebol []\ngreeting: {" + greeting + "}\n");
    }

    private void start(Path folder, String... arguments) throws IOException {
        List<String> command = Stream.concat(Stream.of(JAVA, "-jar", DEV_JAR), Stream.of(arguments)).toList();
        session = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true).start();
        said = session.inputReader(StandardCharsets.UTF_8);
        typed = session.outputWriter(StandardCharsets.UTF_8);
        assertThat(said.readLine()).startsWith("Serving ");
        assertThat(said.readLine()).startsWith("http://127.0.0.1:");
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

    private String readUntil(String part) throws IOException {
        StringBuilder read = new StringBuilder();
        String line = said.readLine();
        while (line != null) {
            read.append(line).append('\n');
            if (line.contains(part)) {
                return read.toString();
            }
            line = said.readLine();
        }
        throw new AssertionError("it ended without saying " + part + ", after: " + read);
    }

    @Test
    @DisplayName("a changed file starts the app afresh, with what is typed going to the new one")
    void startsAfresh() throws Exception {
        start(elsewhere, "-q", app.toString());
        assertSaid("hello 0");
        type("one");
        assertSaid("hello 1 one");

        greetWith("goodbye");

        assertSaid("changed: part.reb", "goodbye 0");
        type("two");
        assertSaid("goodbye 1 two");
        save("main.reb", COUNTING_LINES.replace("count: 0", "count: 10"));
        assertSaid("changed: main.reb", "goodbye 10");
    }

    @Test
    @DisplayName("a changed app.reb starts the app afresh, and says what it names that only a new run brings")
    void saysWhatNeedsANewRun() throws Exception {
        save("app.reb", """
                title: "Counts"
                """);
        start(elsewhere, "-q", app.toString());
        assertSaid("hello 0");

        save("app.reb", """
                title: "Counts"
                requires: [postgres]
                """);

        assertSaid(
                "app.reb has changed: start this again for the app to have the extensions, product and icon it names.",
                "changed: app.reb", "hello 0");
    }

    @Test
    @DisplayName("a changed title needs no new run, so nothing but the change is said")
    void saysNothingOfWhatARestartBrings() throws Exception {
        save("app.reb", """
                title: "Counts"
                requires: [sqlite postgres]
                """);
        start(elsewhere, "-q", app.toString());
        assertSaid("hello 0");

        save("app.reb", """
                title: "Counts more"
                requires: [sqlite  postgres]
                """);

        assertSaid("changed: app.reb", "hello 0");
    }

    @Test
    @DisplayName("a script that does not load leaves the app as it was, and mending it starts the app afresh")
    void carriesOnWhileAScriptIsBroken() throws Exception {
        start(elsewhere, "-q", app.toString());
        assertSaid("hello 0");
        type("one");
        assertSaid("hello 1 one");

        save("part.reb", "Rebol []\ngreeting: [{half}\n");
        assertSaid("changed: part.reb", "part.reb does not load, so nothing was started again:");
        assertThat(said.readLine()).contains("Syntax error");
        type("two");
        assertThat(readUntil("two")).endsWith("hello 2 two\n");

        greetWith("mended");
        assertSaid("changed: part.reb", "mended 0");
    }

    @Test
    @DisplayName("an app that stops at an error, or quits, is started again by the next change")
    void startsAgainAfterAnEnding() throws Exception {
        start(elsewhere, "-q", app.toString());
        assertSaid("hello 0");
        type("fail");
        assertThat(readUntil("The app stopped at an error.")).contains("divide by zero");

        greetWith("again");
        assertSaid("changed: part.reb", "again 0");
        type("quit");
        assertSaid("The app quit with status 3. The next change starts it again.");

        greetWith("once more");
        assertSaid("changed: part.reb", "once more 0");
    }

    private void saveAppThatStartsProgram() throws IOException {
        Files.writeString(elsewhere.resolve("Waits.java"), """
                void main() throws InterruptedException {
                    new java.util.concurrent.CountDownLatch(1).await();
                }
                """);
        save("main.reb", """
                Rebol []
                do %part.reb
                print ["started" call [{JAVA} {Waits.java}]]
                print greeting
                while [line: input] [1 / 0]
                """.replace("JAVA", JAVA));
    }

    private ProcessHandle readStartedProgram() throws IOException {
        String[] lines = readUntil("started ").split("\n");
        long number = Long.parseLong(lines[lines.length - 1].substring("started ".length()));
        ProcessHandle program = ProcessHandle.of(number).orElseThrow();
        programs.add(program);
        return program;
    }

    @Test
    @DisplayName("a program the app started is ended before the app is started again, also when the app stopped at an error")
    void endsProgramsBeforeStartingAgain() throws Exception {
        saveAppThatStartsProgram();
        start(elsewhere, "-q", app.toString());
        ProcessHandle first = readStartedProgram();
        assertSaid("hello");

        greetWith("again");
        ProcessHandle second = readStartedProgram();
        assertThat(first.isAlive()).isFalse();
        assertSaid("again");

        type("fail");
        readUntil("The app stopped at an error.");
        greetWith("once more");
        ProcessHandle third = readStartedProgram();
        assertThat(second.isAlive()).isFalse();
        assertThat(third.isAlive()).isTrue();
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows ends a process without telling it, so the dev tools end its programs with it")
    @DisplayName("a program the app started is ended when the session is told to stop")
    void endsProgramsWithTheSession() throws Exception {
        saveAppThatStartsProgram();
        start(elsewhere, "-q", app.toString());
        ProcessHandle program = readStartedProgram();
        assertSaid("hello");

        session.destroy();

        program.onExit().get(20, TimeUnit.SECONDS);
        assertThat(session.waitFor(20, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("given inside the app's folder, a file read there is watched, and one the app writes there is not")
    void watchesWhatIsReadHere() throws Exception {
        save("words.txt", "first");
        save("saved.txt", "nothing yet");
        save("main.reb", COUNTING_LINES.replace("count: 0", "count: 0 read %saved.txt print read/string %words.txt"));
        start(app, "-q", "main.reb");
        assertSaid("first", "hello 0");

        type("save");
        assertSaid("hello 1 save");
        save("words.txt", "second");

        assertSaid("changed: words.txt", "second", "hello 0");
    }

    @Test
    @DisplayName("an app whose app.reb names another entry is started from that one")
    void startsFromTheEntryDeclaredNow() throws Exception {
        start(elsewhere, "-q", app.toString());
        assertSaid("hello 0");

        save("other.reb", "Rebol []\nprint {the other entry}\n");
        save("app.reb", "entry: %other.reb\n");

        assertSaid("changed: app.reb", "the other entry", "The app has ended. The next change starts it again.");
    }

    @Test
    @DisplayName("the app's arguments and folder are those of jebol, whichever run it is")
    void givesTheAppItsArguments() throws Exception {
        save("main.reb", """
                Rebol []
                do %part.reb
                print [greeting mold system/options/args]
                print what-dir
                """);
        start(elsewhere, "-q", app.toString(), "one", "--port", "80");
        assertSaid("hello [{one} {--port} {80}]".replace('{', '"').replace('}', '"'));
        assertThat(said.readLine()).endsWith("/elsewhere/");
        assertSaid("The app has ended. The next change starts it again.");

        greetWith("again");

        assertSaid("changed: part.reb", "again [{one} {--port} {80}]".replace('{', '"').replace('}', '"'));
        assertThat(said.readLine()).endsWith("/elsewhere/");
    }
}
