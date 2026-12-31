package dev.jebol.application;

import dev.jebol.debug.dap.Message;
import dev.jebol.devtools.llm.AnLlmsProgram;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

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
    private Process sharedService;

    @BeforeEach
    void makeAnAppFromTheWindow() throws IOException {
        String tools = System.getProperty("jebol.devtoolsJar");
        app = TheDevtoolsApp.copiedIntoOnTheWholeMachine(scratch).openWindow("to-rebol-file {" + tools + "}");
        app.answerTo("""
                workbench/java: dirize to-rebol-file {%s}
                start-new clean-path %%counter/ "Counter" "dev.jebol.counter" ["--desktop"]
                """.formatted(System.getProperty("java.home")));
        app.waitUntil("empty? workbench/pending");
        assertThat(app.answerTo("workbench/folder"))
                .as(() -> app.answerTo("reduce [asked-of-user workbench/printed workbench/tools workbench/java]"))
                .isEqualTo(app.answerTo("""
                        dirize to-real-file %counter/
                        """));
    }

    @AfterEach
    void stopWhatRuns() throws IOException, InterruptedException {
        try {
            app.answerTo("stop-command");
        } finally {
            if (sharedService != null) {
                try {
                    if (sharedService.isAlive() && Files.isRegularFile(serviceConnection())) {
                        Process stopping = startDevtools("stop-service", "--rebol");
                        assertThat(stopping.waitFor(15, TimeUnit.SECONDS)).isTrue();
                        assertThat(stopping.exitValue()).isZero();
                        assertThat(sharedService.waitFor(15, TimeUnit.SECONDS)).isTrue();
                    }
                } finally {
                    sharedService.descendants().forEach(ProcessHandle::destroyForcibly);
                    sharedService.destroyForcibly();
                    sharedService.waitFor(10, TimeUnit.SECONDS);
                }
            }
        }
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
    @DisplayName("a second client sees the paused line and reads the real app's output once")
    void reportsTheStoppedApp() throws IOException {
        runToLineSix();
        app.answerTo("""
                answers: copy []
                hear-status: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        unless messages/is-answer 'get-app-status message [cause-error 'user 'message "Bad status"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run] :hear-status
                service/take-message viewer mold reduce [1 'open-app workbench/folder]
                service/take-message viewer "[2 get-app-status]"
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1/4")).isEqualTo("[paused %main.reb 6 reason breakpoint]");
        assertThat(app.answerTo("answers/1/6")).contains("adding 10");
        app.answerTo("""
                service/take-message viewer "[3 get-app-status]"
                """);
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("empty? answers/2/6")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a block is checked with the client's words and the line inside a panel that stops a layout is reported")
    void checksADialect() {
        app.answerTo("""
                answers: copy []
                hear-check: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        request: either message/1 = 2 ['evaluate-code] ['check-dialect]
                        unless messages/is-answer request message [cause-error 'user 'message "Bad check"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run code] :hear-check
                ask: func [request] [service/take-message viewer mold request]
                ask reduce [1 'open-app workbench/folder]
                ask [2 evaluate-code "corner: 10x10"]
                """);
        app.waitUntil("not empty? answers");
        app.answerTo("""
                ask [3 check-dialect draw "box corner 20x20" target session]
                """);
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("answers/2")).contains("draw reads all of it", "box 10x10 20x20");
        app.answerTo("""
                ask [4 check-dialect layout {panel 2 [
                    label "Name"
                    buttn "Go"
                ]}]
                """);
        app.waitUntil("3 = length? answers");
        assertThat(app.answerTo("answers/3")).contains("It stops at line 3: buttn", "line 2: label");
        app.answerTo("""
                ask [5 check-dialect draw "box (quit) 2x2"]
                """);
        app.waitUntil("4 = length? answers");
        assertThat(app.answerTo("answers/4")).contains("(quit) is not evaluated here");
        app.answerTo("""
                ask [6 check-dialect draw "box corner 20x20"]
                """);
        app.waitUntil("5 = length? answers");
        assertThat(app.answerTo("answers/5")).contains("box 10x10 20x20");
        app.answerTo("""
                ask [7 check-dialect layout {label (rejoin ["Hel" "lo"])}]
                """);
        app.waitUntil("6 = length? answers");
        assertThat(app.answerTo("answers/6")).contains("layout reads all of it", "Hello");
        app.answerTo("service/disconnect viewer");
    }

    @Test
    @DisplayName("a language word is compared with Rebol until the client defines a different function")
    void describesTheClientsWord() {
        app.answerTo("""
                answers: copy []
                hear-help: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        request: either message/1 = 3 ['evaluate-code] ['describe-word]
                        unless messages/is-answer request message [cause-error 'user 'message "Bad help"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run code] :hear-help
                ask: func [request] [service/take-message viewer mold request]
                ask reduce [1 'open-app workbench/folder]
                ask [2 describe-word "append"]
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1")).contains("APPEND series value", "Rebol 3.22.5 has it too")
                .doesNotContain("^[", "== language");
        app.answerTo("""
                ask [3 evaluate-code "append: func [{Adds one} number] [number + 1]"]
                """);
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("answers/2/2")).isEqualTo("succeeded");
        app.answerTo("""
                ask [4 describe-word "append"]
                """);
        app.waitUntil("3 = length? answers");
        assertThat(app.answerTo("answers/3")).contains("APPEND number", "Adds one").doesNotContain("Rebol 3.22.5");
        app.answerTo("service/disconnect viewer");
    }

    @Test
    @DisplayName("a client asks for a dialect, just one command, or an explanation of an unknown command")
    void describesADialect() {
        app.answerTo("""
                answers: copy []
                hear-description: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        unless messages/is-answer 'describe-dialect message [cause-error 'user 'message "Bad description"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run code] :hear-description
                ask: func [request] [service/take-message viewer mold request]
                ask reduce [1 'open-app workbench/folder]
                ask [2 describe-dialect draw]
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1")).contains("succeeded text", "box: pair! pair! decimal!", "translate: pair!");
        app.answerTo("""
                ask [3 describe-dialect draw "box"]
                """);
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("answers/2")).contains("box: pair! pair! decimal!", "corner to corner")
                .doesNotContain("translate");
        app.answerTo("""
                ask [4 describe-dialect draw "boxes"]
                """);
        app.waitUntil("3 = length? answers");
        assertThat(app.answerTo("answers/3")).contains("failed reason", "no command boxes");
    }

    @Test
    @DisplayName("a confined script reads only from the chosen folder with permission and reports refused services")
    void confinesAScript() throws IOException {
        Path data = Files.createDirectory(scratch.resolve("counter/data"));
        Files.writeString(data.resolve("note.txt"), "remember this");
        Files.writeString(data.resolve("ask.reb"), """
                Rebol []
                print "begun"
                try [now]
                read/string %note.txt
                """);
        app.answerTo("""
                answers: copy []
                hear-outcome: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        unless messages/is-answer 'run-script message [cause-error 'user 'message "Bad outcome"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run code] :hear-outcome
                ask: func [request] [service/take-message viewer mold request]
                ask reduce [1 'open-app workbench/folder]
                ask [2 run-script %data/ask.reb]
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1")).contains("succeeded", "begun", "refused clock", "refused files")
                .doesNotContain("remember this");
        app.answerTo("ask [3 run-script %data/ask.reb grant [read]]");
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("answers/2")).contains("remember this", "used files", "refused clock");
        app.answerTo("""
                ask [4 run-script "read/string %note.txt" grant [read] folder %data/]
                """);
        app.waitUntil("3 = length? answers");
        assertThat(app.answerTo("answers/3")).contains("remember this", "used files");
        app.answerTo("""
                ask [5 run-script "print {begun} forever []" timeout 1]
                """);
        app.waitUntil("4 = length? answers");
        assertThat(app.answerTo("answers/4")).contains("stopped", "begun");
    }

    @Test
    @DisplayName("a question waiting for its own process cannot run after code permission is withdrawn")
    void withdrawsAccessWhileTheSessionStarts() {
        app.answerTo("""
                answers: copy []
                hear-refusal: func [message] [if message/1 = 2 [append/only answers message]]
                viewer: service/connect "Observer" [run code] :hear-refusal
                service/take-message viewer mold reduce [1 'open-app workbench/folder]
                service/take-message viewer {[2 evaluate-code "write %should-not-run.txt {ran}"]}
                make-dir/deep %counter/.jebol/
                write %counter/.jebol/ai.json {{"on":true,"allowed":["run"]}}
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1")).contains("failed", "permission");
        assertThat(scratch.resolve("counter/should-not-run.txt")).doesNotExist();
        app.answerTo("service/disconnect viewer");
    }

    @Test
    @DisplayName("questions share a private session until its code takes too long")
    void asksInAPrivateSession() {
        app.answerTo("""
                answers: copy []
                hear-answer: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        unless messages/is-answer 'evaluate-code message [cause-error 'user 'message "Bad answer"]
                        append/only answers message
                    ]
                ]
                ask: func [client request] [service/take-message client mold request]
                viewer: service/connect "Observer" [run code] :hear-answer
                other: service/connect "Other" [run code] :hear-answer
                foreach client reduce [viewer other] [ask client reduce [1 'open-app workbench/folder]]
                ask viewer [2 evaluate-code "my-total: 40"]
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1")).isEqualTo("[2 succeeded value \"40\" type integer! output \"\"]");
        app.answerTo("""
                ask viewer [3 evaluate-code "my-total + 2" target session]
                """);
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("answers/2/4")).isEqualTo("\"42\"");
        app.answerTo("""
                ask other [4 evaluate-code "my-total"]
                """);
        app.waitUntil("3 = length? answers");
        assertThat(app.answerTo("answers/3")).contains("failed", "my-total");
        app.answerTo("""
                service/disconnect other
                ask viewer [5 evaluate-code "forever []" timeout 1]
                """);
        app.waitUntil("4 = length? answers");
        assertThat(app.answerTo("answers/4")).contains("failed", "session", "words");
        app.answerTo("""
                ask viewer [6 evaluate-code "my-total"]
                """);
        app.waitUntil("5 = length? answers");
        assertThat(app.answerTo("answers/5")).contains("failed", "my-total");
        app.answerTo("service/disconnect viewer");
    }

    @Test
    @DisplayName("a question at a breakpoint sees the local word and only what the question printed")
    void asksAboutALocalWord() throws IOException {
        runToLineSix();
        app.answerTo("""
                answers: copy []
                hear-value: func [message] [
                    if message/1 = 2 [
                        unless messages/is-answer 'evaluate-code message [cause-error 'user 'message "Bad answer"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run code] :hear-value
                service/take-message viewer mold reduce [1 'open-app workbench/folder]
                service/take-message viewer {[2 evaluate-code "print amount amount + 1"]}
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("copy/part answers/1 7")).isEqualTo("[2 succeeded value \"11\" type integer! output]");
        assertThat(app.answerTo("answers/1/8")).isEqualTo("\"10^/\"");
        assertThat(app.answerTo("workbench/line")).isEqualTo("6");
    }

    @Test
    @DisplayName("a second client sees the running app's own controls and picture and the app goes on")
    void showsTheRunningWindow() throws IOException {
        save("""
                Rebol [title: "Counter"]
                view/no-wait/options [add-note: button "Add"] [title: "My notes"]
                print "ready to add"
                forever [wait 0.1]
                """);
        app.answerTo("watch-files  press 'run");
        app.waitUntil("find mold workbench/printed {ready to add}");
        app.answerTo("""
                answers: copy []
                hear-windows: func [message] [
                    if message/1 = 2 [
                        unless messages/is-answer 'list-windows message [cause-error 'user 'message "Bad windows"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run use] :hear-windows
                service/take-message viewer mold reduce [1 'open-app workbench/folder]
                service/take-message viewer "[2 list-windows with-picture]"
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1/2")).as(() -> app.answerTo("mold copy/part answers/1 4")).isEqualTo("succeeded");
        assertThat(app.answerTo("answers/1/4")).contains("My notes", "button name add-note text \"Add\"");
        assertThat(app.answerTo("copy/part answers/1/6 8")).isEqualTo("#{89504E470D0A1A0A}");
        app.waitUntil("not debugger/is-stopped");
    }

    @Test
    @DisplayName("a click changes the real window and is repeated only after a save starts a new run")
    void repeatsTheClickAfterASave() throws IOException {
        String source = """
                Rebol [title: "Notes"]
                view/no-wait [
                    add: button "Add" do [view/no-wait [label "Saved"]]
                ]
                print "ready for clicks"
                forever [wait 0.1]
                """;
        save(source);
        app.answerTo("watch-files  press 'run");
        app.waitUntil("find mold workbench/printed {ready for clicks}");
        app.answerTo("""
                answers: copy []
                hear-steps: func [message] [
                    if all [integer? message/1 message/1 > 1] [
                        kind: either message/1 = 2 ['perform-steps] ['repeat-steps]
                        unless messages/is-answer kind message [cause-error 'user 'message "Bad answer"]
                        append/only answers message
                    ]
                ]
                viewer: service/connect "Observer" [run use] :hear-steps
                service/take-message viewer mold reduce [1 'open-app workbench/folder]
                service/take-message viewer mold [2 perform-steps {click add expect [sees "Saved"]}]
                """);
        app.waitUntil("not empty? answers");
        assertThat(app.answerTo("answers/1")).contains("2 succeeded windows", "Saved");
        app.answerTo("service/take-message viewer { [3 repeat-steps] }");
        app.waitUntil("2 = length? answers");
        assertThat(app.answerTo("answers/2")).contains("3 failed", "already");

        save(source.replace("ready for clicks", "ready again"));
        app.waitUntil("find mold workbench/printed {ready again}");
        app.answerTo("service/take-message viewer { [4 repeat-steps] }");
        app.waitUntil("3 = length? answers");
        assertThat(app.answerTo("answers/3")).contains("4 succeeded windows", "Saved");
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
    @DisplayName("running to a line stops there without leaving a breakpoint in the window")
    void runsToALine() throws IOException {
        runToLineSix();
        app.answerTo("""
                click-line 6
                send-request [run-to-line %main.reb 9]
                """);
        app.waitUntil("""
                empty? workbench/pending
                debugger/is-stopped
                workbench/line = 9
                """);
        assertThat(app.answerTo("workbench/breakpoints")).isEqualTo("[]");
        assertThat(app.answerTo("workbench/printed")).contains("adding 30");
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
        long started = Long.parseLong(app.answerTo("job: commands/find-job workbench/folder 'run job/process"));
        ProcessHandle command = ProcessHandle.of(started).orElseThrow();
        ProcessHandle running = command.children().findFirst().orElseThrow();

        app.answerTo("press 'stop");

        command.onExit().join();
        running.onExit().join();
        assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped");
        assertThat(app.answerTo("mold workbench/printed")).doesNotContain("adding 20");
    }

    private Path serviceData() {
        return scratch.resolve("service home/Library/Application Support");
    }

    private Path serviceConnection() {
        return serviceData().resolve("dev.jebol.devtools/service/connection.reb");
    }

    private void connectWindowToService() throws IOException, InterruptedException {
        sharedService = startCommand("jebol.devtoolsAppJar", "--service");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        while (Files.notExists(serviceConnection()) && System.nanoTime() < deadline) {
            if (sharedService.waitFor(50, TimeUnit.MILLISECONDS)) {
                break;
            }
        }
        assertThat(serviceConnection()).isRegularFile();
        app.answerTo("unview workbench/window  service/disconnect workbench/client");
        app = TheDevtoolsApp.copiedIntoOnTheWholeMachine(Files.createDirectory(scratch.resolve("shared window")));
        app.answerTo("system/options/data: dirize to-rebol-file {" + serviceData().resolve("dev.jebol.devtools") + "}");
        app.load("window.reb");
        assertThat(app.answerTo("""
                do %owner-link.reb
                owner-link/connect
                """)).isEqualTo("#(true)");
        app.answerTo("open-window/through none dirize to-rebol-file {" + scratch.resolve("counter") + "}");
        app.waitUntil("workbench/folder  not workbench/opening?  workbench/file = %main.reb");
    }

    private Process startDevtools(String... words) throws IOException {
        return startCommand("jebol.devtoolsJar", words);
    }

    private Process startCommand(String jarProperty, String... words) throws IOException {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar",
                System.getProperty(jarProperty)));
        command.addAll(List.of(words));
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.resolve("counter").toFile())
                .redirectError(scratch.resolve(words[0].replace("--", "") + ".log").toFile());
        starting.environment().put("HOME", scratch.resolve("service home").toString());
        String data = Files.createDirectories(serviceData()).toString();
        starting.environment().put("APPDATA", data);
        starting.environment().put("XDG_DATA_HOME", data);
        return starting.start();
    }

    @Test
    @DisplayName("an LLM works on the app that the window runs, and the window lists what it does")
    void whatAnLlmDoesIsListed() throws Exception {
        save(COUNTER);
        connectWindowToService();
        app.answerTo("send-request [allow-llm [run debug code]]  press 'run");
        app.waitUntil("workbench/ai-enabled?");
        app.waitUntil("find mold workbench/printed {total 60}");
        Process llm = startDevtools("mcp");
        try (AnLlmsProgram asking = new AnLlmsProgram(llm.getOutputStream(), llm.getInputStream())) {
            asking.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
            assertThat(asking.use("run_app", Message.empty().with("wait", 0))).contains("already running");
            app.waitUntil("find mold sharing/work {LLM: works on this app}");

            assertThat(asking.use("evaluate", Message.empty().with("code", "total + 1").with("in", "app")))
                    .contains("61");
            app.answerTo("press 'ai-tab");
            app.waitUntil("find mold sharing/work {LLM: runs code: total + 1}");
            assertThat(app.answerTo("workbench/page")).isEqualTo("ai");

            assertThat(asking.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 6)))
                    .contains("main.reb", "6");
            app.answerTo("send-request [restart-app]");
            app.waitUntil("workbench/page = 'code  debugger/is-stopped  not empty? workbench/values");
            assertThat(app.answerTo("get-face face-of 'status")).contains("Paused at main.reb:6");
            assertThat(valueOf("amount")).isEqualTo("\"10\"");
            asking.use("clear_breakpoints");
            asking.use("resume", Message.empty().with("how", "on").with("wait", 0));
            app.waitUntil("workbench/running?  not debugger/is-stopped");
        } finally {
            if (!llm.waitFor(10, TimeUnit.SECONDS)) {
                llm.destroyForcibly().waitFor();
            }
        }

        assertThat(app.answerTo("workbench/running?")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("an app opened in a terminal is joined, shows what it prints and where it stops, and is ended by Stop")
    void anAppOpenedElsewhereIsJoined() throws IOException, InterruptedException {
        save(COUNTER.replace("forever [wait 1]", "forever [wait 0.2 add-up 1]"));
        connectWindowToService();
        Process opened = startDevtools("run", "--screen=window", "--debug-port", "0");
        try {
            app.waitUntil("debugger/connection  find mold workbench/printed {adding 1}");
            assertThat(app.answerTo("get-face face-of 'status")).contains("Running");
            app.answerTo("click-line 6");
            app.waitUntil("debugger/is-stopped  not empty? workbench/values  workbench/values/1/is-open");
            assertThat(valueOf("amount")).isEqualTo("\"1\"");

            app.answerTo("press 'stop");

            opened.onExit().orTimeout(60, TimeUnit.SECONDS).join();
            app.waitUntil("not workbench/running?");
            assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped");
        } finally {
            List<ProcessHandle> all = Stream.concat(opened.descendants(), Stream.of(opened.toHandle())).toList();
            List<CompletableFuture<ProcessHandle>> ends = all.stream().map(ProcessHandle::onExit).toList();
            all.forEach(ProcessHandle::destroyForcibly);
            ends.forEach(CompletableFuture::join);
        }
    }

    @Test
    @DisplayName("the tests run in the app that is open, and are listed without passing for work of the LLM's")
    void theTestsAreListed() throws IOException {
        save(COUNTER);
        Files.createDirectories(scratch.resolve("counter/tests"));
        Files.writeString(scratch.resolve("counter/tests/first.reb"), """
                Rebol [title: "Tests"]
                test "it adds up" [expect [total = 60]]
                test "it adds more" [
                    expect [total < 60]
                ]
                """);
        app.answerTo("watch-files  press 'run");
        app.waitUntil("find mold workbench/printed {total 60}");

        app.answerTo("do-face face-of 'on-tests  press 'run-tests");
        app.waitUntil("not testing/running?");

        assertThat(app.answerTo("get-facet first select face-of 'test-list 'faces 'contents"))
                .contains("1 passed, 1 failed", "tests/first.reb  it adds up", "tests/first.reb:4  it adds more");
        assertThat(app.answerTo("is-chosen 'on-tests")).isEqualTo("#(true)");
        assertThat(app.answerTo("workbench/running?")).isEqualTo("#(true)");
        app.answerTo("""
                repeat at length? testing/outcomes [
                    unless testing/outcomes/:at/passed [choose-test at + 1]
                ]
                """);
        assertThat(app.answerTo("reduce [workbench/file workbench/line]")).isEqualTo("[%tests/first.reb 4]");
    }

    @Test
    @DisplayName("allowing AI writes the app's settings and the file that connects an LLM, and nothing starts again")
    void allowingAiConnectsAnLlm() throws IOException {
        save(COUNTER);
        app.answerTo("press 'run");
        app.waitUntil("find mold workbench/printed {total 60}");

        app.answerTo("set-face face-of 'let-code false  set-face face-of 'let-llm true  press 'let-llm");
        app.waitUntil("not ai-command/is-running");

        assertThat(scratch.resolve("counter/.jebol/ai.json")).content().contains("true", "debug").doesNotContain("code");
        assertThat(scratch.resolve("counter/.mcp.json")).content().contains("jebol-devtools", "mcp");
        assertThat(app.answerTo("mold sharing/work")).contains("AI is on for this app");
        app.answerTo("watch-ai-settings");
        assertThat(app.answerTo("list-abilities")).doesNotContain("code");
        assertThat(app.answerTo("printed: mold workbench/printed  equal? find printed {total 60} "
                + "find/last printed {total 60}")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("what the dev tools refuse is shown, and the command is said to have failed")
    void aRefusalIsShown() throws IOException {
        Files.writeString(scratch.resolve("counter/app.reb"), "title: 1");

        app.answerTo("press 'run");
        app.waitUntil("not workbench/running?");

        assertThat(app.answerTo("mold workbench/printed")).contains("app.reb is not right");
        assertThat(app.answerTo("get-face face-of 'status")).contains("Failed");
    }
}
