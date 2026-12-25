package org.jebol.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
class TheWindowWorksTheDevtoolsEndToEndTest {

    private static final String COUNTER = """
            Rebol [title: "Counter"]
            total: 0
            add-up: func [amount /local sum] [
                sum: total + amount
                print ["adding" amount]
                total: sum
            ]
            repeat n 3 [add-up n * 10]
            print ["total" total]
            forever [wait 1]
            """;

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void makeAnAppFromTheWindow() throws IOException {
        String tools = System.getProperty("jebol.devtoolsJar");
        app = TheDevtoolsApp.copiedIntoOnTheWholeMachine(scratch).openWindow("to-rebol-file {" + tools + "}");
        app.answerTo("""
                workbench/java: dirize to-rebol-file {%s}
                start-new clean-path %%counter/ "Counter" "org.jebol.counter" ["--desktop"]
                """.formatted(System.getProperty("java.home")));
        app.waitUntil("not command/is-running");
        assertThat(app.answerTo("command/ended"))
                .as(() -> app.answerTo("reduce [asked-of-user workbench/printed workbench/tools workbench/java]"))
                .isEqualTo("0");
    }

    @AfterEach
    void stopWhatRuns() {
        app.answerTo("stop-command");
    }

    private void save(String script) throws IOException {
        Files.writeString(scratch.resolve("counter/main.reb"), script);
    }

    private void runToLineSix() throws IOException {
        save(COUNTER);
        app.answerTo("watch-files  click-line 6  press 'run");
        app.waitUntil("debugger/is-stopped  not empty? workbench/values  workbench/values/1/is-open");
    }

    private String valueOf(String name) {
        return app.answerTo("""
                found: none
                foreach row workbench/values [if row/name = "%s" [found: row/value]]
                found
                """.formatted(name));
    }

    @Test
    @DisplayName("the window writes a new app with the dev tools and opens it, and what they print is shown")
    void aNewAppIsMadeAndOpened() {
        assertThat(app.answerTo("equal? workbench/folder clean-path %counter/")).isEqualTo("#(true)");
        assertThat(app.answerTo("mold workbench/printed")).contains("Wrote Counter in");
        assertThat(scratch.resolve("counter/app.reb")).isRegularFile();
    }

    @Test
    @DisplayName("a run stops at the line that was clicked, and shows the calls, the line and its words")
    void aRunStopsAtTheLine() throws IOException {
        runToLineSix();

        assertThat(app.answerTo("workbench/line")).isEqualTo("6");
        assertThat(app.answerTo("length? workbench/calls")).isEqualTo("2");
        assertThat(valueOf("amount")).isEqualTo("\"10\"");
    }

    @Test
    @DisplayName("choosing the call below shows its line and words")
    void theCallBelowIsShown() throws IOException {
        runToLineSix();

        app.answerTo("choose-call 2");
        app.waitUntil("not empty? workbench/values  workbench/values/1/is-open");

        assertThat(app.answerTo("workbench/line")).isEqualTo("8");
        assertThat(valueOf("n")).isEqualTo("\"1\"");
    }

    @Test
    @DisplayName("a value is changed, and the script goes on with it")
    void aValueIsChanged() throws IOException {
        runToLineSix();

        app.answerTo("""
                repeat at length? workbench/values [
                    if workbench/values/:at/name = "sum" [choose-value at]
                ]
                set-face face-of 'new-value "500"
                press 'change
                """);
        app.waitUntil("""
                not empty? workbench/values  workbench/values/1/is-open  workbench/values/3/value = "500\"""");
        app.answerTo("click-line 6  press 'go");
        app.waitUntil("find mold workbench/printed {total 550}");
    }

    @Test
    @DisplayName("what is typed is evaluated in the call that is shown")
    void whatIsTypedIsEvaluated() throws IOException {
        runToLineSix();

        app.answerTo("set-face face-of 'source-typed {amount * 7}  press 'evaluate");

        app.waitUntil("find workbench/printed {== 70}");
    }

    @Test
    @DisplayName("a step goes to the next line")
    void aStepGoesOn() throws IOException {
        runToLineSix();

        app.answerTo("press 'over");

        app.waitUntil("debugger/is-stopped  workbench/line = 8");
    }

    @Test
    @DisplayName("a save starts the app again, the window shows the file as it was saved, and the breakpoint still stops it")
    void aSaveStartsTheAppAgain() throws IOException {
        runToLineSix();

        save(COUNTER.replace("n * 10", "n * 1000"));

        app.waitUntil("find mold workbench/printed {adding 1000}  debugger/is-stopped  "
                + "find workbench/source/8 {1000}  not empty? workbench/values  workbench/values/1/is-open");
        assertThat(valueOf("amount")).isEqualTo("\"1000\"");
        assertThat(app.answerTo("workbench/line")).isEqualTo("6");
    }

    @Test
    @DisplayName("Stop ends the app that runs, and nothing it started is left")
    void stopEndsTheApp() throws IOException {
        runToLineSix();
        long started = Long.parseLong(app.answerTo("command/process"));
        ProcessHandle command = ProcessHandle.of(started).orElseThrow();
        ProcessHandle running = command.children().findFirst().orElseThrow();

        app.answerTo("press 'stop");

        command.onExit().join();
        running.onExit().join();
        assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped");
        assertThat(app.answerTo("mold workbench/printed")).doesNotContain("adding 20");
    }

    @Test
    @DisplayName("what the dev tools refuse is shown, and the command is said to have failed")
    void aRefusalIsShown() throws IOException {
        Files.writeString(scratch.resolve("counter/app.reb"), "title: 1");

        app.answerTo("press 'run");
        app.waitUntil("not command/is-running");

        assertThat(app.answerTo("mold workbench/printed")).contains("app.reb is not right");
        assertThat(app.answerTo("get-face face-of 'status")).contains("Failed");
    }
}
