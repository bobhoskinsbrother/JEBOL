package org.jebol.devtools;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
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
}
