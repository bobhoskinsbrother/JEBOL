package org.jebol.devtools;

import org.jebol.debug.dap.AnEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("runs-on-a-phone")
@Timeout(900)
class TheExampleAppRunsOnAPhoneWhileItIsWrittenTest {

    private static final String PHONE = System.getProperty("jebol.phone");
    private static final Path ADB = AndroidSdk.find(System.getenv()).orElseThrow().resolve("platform-tools/adb");
    private static final Duration TO_SHOW = Duration.ofSeconds(60);

    private AnAppBeingWritten app;

    @TempDir
    Path scratch;

    @BeforeEach
    void copyAppAndWakePhone() throws Exception {
        app = AnAppBeingWritten.fromTheExampleIn(scratch);
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP");
        adb("shell", "wm", "dismiss-keyguard");
    }

    @AfterEach
    void stop() throws Exception {
        app.close();
        adb("shell", "am", "force-stop", TheExampleApp.IDENTITY);
    }

    private static String adb(String... arguments) throws IOException, InterruptedException {
        Process running = new ProcessBuilder(Stream.concat(
                Stream.of(ADB.toString(), "-s", PHONE), Stream.of(arguments)).toList())
                .redirectErrorStream(true).start();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", arguments) + "\n" + output).isZero();
        return output;
    }

    private static void waitUntilOnScreen(String text, boolean wanted) throws IOException, InterruptedException {
        long givenUpAt = System.nanoTime() + TO_SHOW.toNanos();
        String screen = adb("exec-out", "uiautomator", "dump", "/dev/tty");
        while (screen.contains(text) != wanted) {
            assertThat(System.nanoTime()).as(screen).isLessThan(givenUpAt);
            screen = adb("exec-out", "uiautomator", "dump", "/dev/tty");
        }
    }

    @Test
    @DisplayName("runApp --android opens the app on the phone, starts it again on a save, shows a problem there, outlives a lost connection, brings the app back when it was left or closed, and gives the phone its port back")
    void runsOnThePhone() throws Exception {
        String portsBefore = adb("reverse", "--list");
        app.save("words.txt", "one");
        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["words" read/string %words.txt]
                do-events
                """);

        app.run("--android", "--device", PHONE);
        app.waitForLine("words one");
        assertThat(adb("reverse", "--list")).isNotEqualTo(portsBefore);

        app.save("words.txt", "two");
        app.waitForLine("words two");

        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["it isn't" "closed"
                """);
        app.waitForLine(line -> line.startsWith("main.reb does not load"));
        waitUntilOnScreen("main.reb does not load", true);

        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["mended" read/string %words.txt]
                do-events
                """);
        app.waitForLine("mended two");
        waitUntilOnScreen("main.reb does not load", false);

        adb("reconnect");
        app.save("words.txt", "three");
        app.waitForLine("mended three");

        adb("shell", "input", "keyevent", "KEYCODE_HOME");
        waitUntilOnScreen(TheExampleApp.IDENTITY, false);
        app.save("words.txt", "four");
        app.waitForLine("mended four");
        waitUntilOnScreen(TheExampleApp.IDENTITY, true);

        adb("shell", "am", "force-stop", TheExampleApp.IDENTITY);
        waitUntilOnScreen(TheExampleApp.IDENTITY, false);
        app.save("words.txt", "five");
        app.waitForLine("mended five");
        waitUntilOnScreen(TheExampleApp.IDENTITY, true);

        app.stopAndSeeThatNothingIsLeft();
        assertThat(adb("reverse", "--list")).isEqualTo(portsBefore);
    }

    private static final String LOOP = """
            REBOL [title: "Notes"]
            do %greet.reb
            count: 40
            forever [
                count: count + 1
                greet count
                wait 0.2
            ]
            """;

    private AnEditor attachTo(Socket connection) throws IOException {
        AnEditor editor = new AnEditor(connection.getInputStream(), connection.getOutputStream());
        editor.initialize();
        editor.attach();
        return editor;
    }

    @Test
    @DisplayName("runApp --android --debug-port lets an editor here stop the app on the phone, look at its words and change them, step into its other files, keep its breakpoints over a save, start it again, let it go, and connect again after the phone was lost")
    void isDebuggedOnThePhone() throws Exception {
        String portsBefore = adb("forward", "--list");
        String main = app.directory().resolve("main.reb").toString();
        app.save("greet.reb", """
                REBOL []
                greet: func [many] [
                    print ["hello" many]
                ]
                """);
        app.save("main.reb", LOOP);

        app.run("--android", "--device", PHONE, "--debug-port", "0");
        String debugging = app.waitForLine(line -> line.startsWith("Debugging at 127.0.0.1:"));
        int port = Integer.parseInt(debugging.substring(debugging.lastIndexOf(':') + 1, debugging.length() - 1));

        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port)) {
            AnEditor editor = attachTo(connection);
            app.waitForLine(line -> line.startsWith("hello "));
            assertThat(editor.setBreakpoints(main, 5)).isEqualTo("5");
            editor.ask("configurationDone");

            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:5");
            assertThat(editor.findPathOfNewestCall()).isEqualTo(main);
            assertThat(editor.evaluate("count: 100")).isEqualTo("100");
            editor.ask("stepIn");
            assertThat(editor.awaitStop()).isEqualTo("step main.reb:6");
            editor.ask("stepIn");
            assertThat(editor.awaitStop()).isEqualTo("step greet:3 main.reb:6");
            assertThat(editor.findPathOfNewestCall()).isEqualTo(app.directory().resolve("greet.reb").toString());
            assertThat(editor.evaluate("many")).isEqualTo("101");
            editor.ask("continue");
            app.waitForLine("hello 101");
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:5");

            app.save("main.reb", LOOP.replace("count: 40", "count: 40\n\n\nprint {saved}"));
            editor.awaitWentOn();
            assertThat(editor.awaitMoved()).isEqualTo("first to 6");
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:6");
            assertThat(editor.setBreakpoints(main, 8)).isEqualTo("8");
            editor.ask("continue");
            app.waitForLine("saved");
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:8");
            assertThat(editor.evaluate("count")).isEqualTo("40");

            editor.evaluate("count: 200");
            editor.ask("restart");
            editor.awaitWentOn();
            app.waitForLine("saved");
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:8");
            assertThat(editor.evaluate("count")).isEqualTo("40");
            editor.leave(false);
        }
        app.waitForLine("hello 45");

        adb("reconnect");
        app.save("main.reb", LOOP.replace("count: 40", "count: 500"));
        app.waitForLine("hello 501");

        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port)) {
            AnEditor editor = attachTo(connection);
            editor.ask("configurationDone");
            editor.leave(true);
        }
        waitUntilOnScreen(TheExampleApp.IDENTITY, false);

        app.stopAndSeeThatNothingIsLeft();
        assertThat(adb("forward", "--list")).isEqualTo(portsBefore);
    }
}
