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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("runs-in-the-simulator")
@Timeout(900)
class TheExampleAppRunsInTheSimulatorWhileItIsWrittenTest {

    private static final String SIMULATOR = System.getProperty("jebol.simulator");

    private AnAppBeingWritten app;

    @TempDir
    Path scratch;

    @BeforeEach
    void copyApp() {
        app = AnAppBeingWritten.fromTheExampleIn(scratch);
    }

    @AfterEach
    void stop() throws Exception {
        app.close();
        simctl("uninstall", TheExampleApp.IDENTITY);
    }

    private static String simctl(String command, String... arguments) throws IOException, InterruptedException {
        List<String> whole = new ArrayList<>(List.of("/usr/bin/xcrun", "simctl", command, SIMULATOR));
        whole.addAll(List.of(arguments));
        Process running = new ProcessBuilder(whole).redirectErrorStream(true).start();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", whole) + "\n" + output).isZero();
        return output;
    }

    @Test
    @DisplayName("runApp --ios opens the app in the simulator, starts it again on a save, says what stopped a script, brings the app back when it was left or closed, and ends it with the build")
    void runsInTheSimulator() throws Exception {
        app.save("words.txt", "one");
        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["words" read/string %words.txt]
                do-events
                """);

        app.run("--ios", "--device", SIMULATOR);
        app.waitForLine("words one");

        app.save("words.txt", "two");
        app.waitForLine("words two");

        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["it isn't" "closed"
                """);
        app.waitForLine(line -> line.startsWith("main.reb does not load"));

        app.save("main.reb", """
                REBOL [title: "Notes"]
                do make error! {not today}
                """);
        app.waitForLine(line -> line.contains("not today"));

        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["mended" read/string %words.txt]
                do-events
                """);
        app.waitForLine("mended two");

        simctl("launch", "com.apple.mobilesafari");
        app.save("words.txt", "three");
        app.waitForLine("mended three");

        simctl("terminate", TheExampleApp.IDENTITY);
        app.waitForLine(line -> line.startsWith("The app has quit"));
        app.save("words.txt", "four");
        app.waitForLine("mended four");
        assertThat(simctl("spawn", "launchctl", "list")).contains(TheExampleApp.IDENTITY);

        app.stopAndSeeThatNothingIsLeft();
        assertThat(simctl("spawn", "launchctl", "list")).doesNotContain(TheExampleApp.IDENTITY);
    }
}
