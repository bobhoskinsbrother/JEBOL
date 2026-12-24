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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("runs-in-the-simulator")
@Timeout(900)
class TheExampleAppRunsInTheSimulatorWhileItIsWrittenTest {

    private static final String SIMULATOR = System.getProperty("jebol.simulator");
    private static final String LOOP = """
            REBOL []
            do %greet.reb
            count: 40
            forever [
                count: count + 1
                greet count
                wait 0.2
            ]
            """;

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

    @Test
    @DisplayName("runApp --ios --debug-port lets an editor here stop the app in the simulator, look at its words and change them, step into its other files, pause it, keep its breakpoints over a save and after the app was closed, and let it go")
    void isDebuggedInTheSimulator() throws Exception {
        String main = app.directory().resolve("main.reb").toString();
        app.save("greet.reb", """
                REBOL []
                greet: func [many] [
                    print ["hello" many]
                ]
                """);
        app.save("main.reb", LOOP);

        app.run("--ios", "--device", SIMULATOR, "--debug-port", "0");
        String debugging = app.waitForLine(line -> line.startsWith("Debugging at 127.0.0.1:"));
        int port = Integer.parseInt(debugging.substring(debugging.lastIndexOf(':') + 1, debugging.length() - 1));

        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port)) {
            AnEditor editor = new AnEditor(connection.getInputStream(), connection.getOutputStream());
            editor.initialize();
            editor.attach();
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

            app.save("main.reb", LOOP.replace("count: 40", "count: 60"));
            editor.awaitWentOn();
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:5");
            assertThat(editor.evaluate("count")).isEqualTo("60");

            simctl("terminate", TheExampleApp.IDENTITY);
            app.waitForLine(line -> line.startsWith("The app has quit"));
            editor.awaitWentOn();
            app.save("main.reb", LOOP.replace("count: 40", "count: 80"));
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:5");
            assertThat(editor.evaluate("count")).isEqualTo("80");

            editor.setBreakpoints(main);
            editor.ask("continue");
            app.waitForLine("hello 82");
            editor.ask("pause");
            assertThat(editor.awaitStop()).startsWith("pause ");
            editor.leave(false);
        }
        app.waitForLine("hello 90");

        app.stopAndSeeThatNothingIsLeft();
    }
}
