package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheWindowSharesTheAppTest {

    private static final String RECORD = """
            workbench/java: %a-jdk/
            workbench/tools: %jebol-devtools.jar
            tests-started: copy []
            ai-started: copy []
            ended-processes: copy []
            connected-to: copy []
            calls-asked: 0
            commands/launch: func [job words] [
                if same? job ai-command [
                    append/only ai-started words
                    job/process: 1
                    job/ended: none
                    exit
                ]
                append/only tests-started words
                tests-command: job
                results-file: job/results
                job/process: 1
            ]
            end-tests-with: func [status printed] [
                tests-command/look: does compose [
                    tests-command/process: none
                    tests-command/ended: (status)
                    copy (printed)
                ]
                commands/poll
            ]
            end-ai-with: func [printed] [
                ai-command/look: does compose [
                    ai-command/process: none
                    ai-command/ended: 0
                    copy (printed)
                ]
                commands/poll
            ]
            debugger/connect: func [port] [
                append connected-to port
                debugger/connection: 'connected
            ]
            debugger/lose: does [debugger/connection: none]
            debugger/ask-calls: func [action] [calls-asked: calls-asked + 1]
            debugger/pause: does []
            end-process: func [process] [append ended-processes process]
            rows-of: func [name] [get-facet first select face-of name 'faces 'contents]
            """;

    @TempDir
    Path scratch;

    private Path mine;
    private TheDevtoolsApp app;

    @BeforeEach
    void openTheWindow() throws IOException {
        mine = Files.createDirectories(scratch.resolve("mine"));
        Files.writeString(mine.resolve("app.reb"), """
                title: "Mine"
                """);
        Files.writeString(mine.resolve("main.reb"), """
                Rebol []
                a: 1
                """);
        Files.createDirectories(mine.resolve("tests"));
        Files.writeString(mine.resolve("tests/first.reb"), """
                Rebol []
                test "it adds" [
                    expect [a = 1]
                ]
                """);
        app = TheDevtoolsApp.copiedInto(scratch).openWindow();
        app.answerTo(RECORD);
        app.answerTo("open-app %mine/");
    }

    private void noteAnOpenApp(int port, int process) throws IOException {
        Files.createDirectories(mine.resolve("build/jebol/run"));
        Files.writeString(mine.resolve("build/jebol/run/open.json"), """
                {"port":%d,"process":%d,"place":"here","address":""}""".formatted(port, process));
    }

    private void writeResults(String json) {
        app.answerTo("""
                make-dir/deep first split-path results-file
                write results-file {%s}
                """.formatted(json));
    }

    @ParameterizedTest
    @CsvSource({"on-tests, tests-part, test-list", "on-llm, llm-part, llm-work", "on-output, output-part, output"})
    @DisplayName("the lower part of the window shows the output, the tests or the LLM, one at a time and in the same room")
    void showsOnePartAtATime(String chosen, String part, String list) {
        String size = "under: face-of 'under  under/gob/size";
        String choose = "do-face face-of 'on-output  do-face face-of 'on-tests  do-face face-of 'on-llm  "
                + "do-face face-of '" + chosen;
        app.answerTo(choose);
        String before = app.answerTo(size);

        app.answerTo(choose + "  " + choose);

        assertThat(app.answerTo("same? workbench/parts/%s first select face-of 'under 'faces".formatted(part)))
                .isEqualTo("#(true)");
        assertThat(app.answerTo(size)).isEqualTo(before);
        assertThat(app.answerTo("reduce [is-chosen 'on-output is-chosen 'on-tests is-chosen 'on-llm]")
                .replace("#(true)", "x")).containsOnlyOnce("x");
        assertThat(app.answerTo("object? face-of '" + list)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("an app that something else has open is connected to, and Run says it is open")
    void joinsTheOpenApp() throws IOException {
        app.answerTo("look-for-open-app");
        assertThat(app.answerTo("connected-to")).isEqualTo("[]");

        noteAnOpenApp(4321, 77);
        app.answerTo("look-for-open-app  look-for-open-app  tell-debugging");

        assertThat(app.answerTo("connected-to")).isEqualTo("[4321]");
        assertThat(app.answerTo("get-face face-of 'status")).contains("the app that was open");
        app.answerTo("press 'run");
        assertThat(app.answerTo("asked-of-user")).contains("The app is open already");
    }

    @Test
    @DisplayName("Stop ends the app that was joined, and it is not joined again")
    void stopsTheOpenApp() throws IOException {
        noteAnOpenApp(4321, 77);
        app.answerTo("look-for-open-app  press 'stop  look-for-open-app");

        assertThat(app.answerTo("ended-processes")).isEqualTo("[77]");
        assertThat(app.answerTo("connected-to")).isEqualTo("[4321]");
        assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped");
    }

    @Test
    @DisplayName("an app that has gone is not tried again, and the next one that is opened is joined")
    void joinsTheNextOne() throws IOException {
        noteAnOpenApp(4321, 77);
        app.answerTo("look-for-open-app  debugger/connection: none  debugger/when-lost  look-for-open-app");
        assertThat(app.answerTo("connected-to")).isEqualTo("[4321]");
        assertThat(app.answerTo("get-face face-of 'status")).contains("no longer open");

        noteAnOpenApp(5432, 78);
        app.answerTo("look-for-open-app");

        assertThat(app.answerTo("connected-to")).isEqualTo("[4321 5432]");
    }

    @Test
    @DisplayName("while the window runs an app of its own, or its tests, no other is looked for")
    void doesNotJoinItsOwn() throws IOException {
        noteAnOpenApp(4321, 77);

        app.answerTo("workbench/running?: true  look-for-open-app  workbench/running?: false");
        app.answerTo("testing/running?: true  look-for-open-app  testing/running?: false");

        assertThat(app.answerTo("connected-to")).isEqualTo("[]");
    }

    @Test
    @DisplayName("what a joined app prints is shown, and that of the window's own run is not shown twice")
    void showsWhatAJoinedAppPrints() throws IOException {
        app.answerTo("debugger/when-printed {once^/}");
        assertThat(app.answerTo("mold workbench/printed")).doesNotContain("once");

        noteAnOpenApp(4321, 77);
        app.answerTo("look-for-open-app  debugger/when-printed {twice^/}");

        assertThat(app.answerTo("mold workbench/printed")).contains("twice");
    }

    @Test
    @DisplayName("the window lists an LLM joining and leaving and clears the list when another app is opened")
    void showsWhoWorksOnThisApp() {
        app.answerTo("""
                make-dir/deep %mine/.jebol/
                write %mine/.jebol/ai.json {{"on":true,"allowed":["run"]}}
                helper: service/connect/llm "Helper" [] func [message] []
                service/take-message helper "[1 open-app %mine/]"
                service/take-message helper "[2 leave-app]"
                """);
        assertThat(app.answerTo("mold rows-of 'llm-work")).contains("Helper connected", "Helper disconnected");
        app.answerTo("""
                make-dir %other/
                write %other/app.reb {title: "Other"}
                open-app %other/
                """);
        assertThat(app.answerTo("mold rows-of 'llm-work")).doesNotContain("Helper");
    }

    @Test
    @DisplayName("what the LLM does is listed, and the list is shown the first time it does something")
    void listsWhatTheLlmDoes() {
        app.answerTo("debugger/when-worked {LLM} {runs code: 1 + 1}");

        assertThat(app.answerTo("mold rows-of 'llm-work")).contains("LLM: runs code: 1 + 1");
        assertThat(app.answerTo("is-chosen 'on-llm")).isEqualTo("#(true)");

        app.answerTo("do-face face-of 'on-output  debugger/when-worked {LLM} {runs the tests}");
        assertThat(app.answerTo("is-chosen 'on-output")).isEqualTo("#(true)");
        assertThat(app.answerTo("length? rows-of 'llm-work")).isEqualTo("2");
    }

    @Test
    @DisplayName("a moment's pause that the LLM makes is not shown, and one that lasts is")
    void passesOverAMomentsPause() {
        app.answerTo("debugger/connection: 'connected  tell-status {as it was}  debugger/is-stopped: true"
                + "  debugger/when-stopped {pause} none  show-lasting-pause  debugger/when-going-on");
        assertThat(app.answerTo("get-face face-of 'status")).contains("as it was");
        assertThat(app.answerTo("calls-asked")).isEqualTo("0");

        app.answerTo("debugger/when-stopped {pause} none  sharing/held-since: now/precise - 0:0:1  show-lasting-pause");
        assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped: pause");
        assertThat(app.answerTo("calls-asked")).isEqualTo("1");
    }

    @Test
    @DisplayName("a pause that the person asked for is shown at once")
    void showsAWantedPause() {
        app.answerTo("debugger/connection: 'connected  press 'pause  debugger/is-stopped: true"
                + "  debugger/when-stopped {pause} none");

        assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped: pause");
    }

    @Test
    @DisplayName("Pause pressed with nothing to pause, or on an app that has gone, does not make the LLM's next pause a stop")
    void forgetsAPauseOfNothing() {
        app.answerTo("tell-status {as it was}  press 'pause  debugger/when-stopped {pause} none");
        assertThat(app.answerTo("get-face face-of 'status")).contains("as it was");

        app.answerTo("debugger/connection: 'connected  press 'pause  debugger/when-lost  tell-status {as it was}"
                + "  debugger/when-stopped {pause} none");
        assertThat(app.answerTo("get-face face-of 'status")).contains("as it was");
    }

    @Test
    @DisplayName("Run tests lists each test with how it went, and a click on a failure shows its line")
    void listsTheTests() {
        app.answerTo("press 'run-tests");
        assertThat(app.answerTo("equal? tests-started/1 reduce [{test} {--results} to-local-file results-file "
                + "to-local-file clean-path %mine/]")).isEqualTo("#(true)");
        writeResults("""
                {"passed":1,"failed":1,"milliseconds":300,"notRun":[],"tests":[
                {"file":"tests/first.reb","name":"it starts","passed":true,"milliseconds":100},
                {"file":"tests/first.reb","name":"it adds","passed":false,"milliseconds":200,"line":3,
                "why":"it is not true\\nmore"}]}""");
        app.answerTo("end-tests-with 1 {}");

        assertThat(app.answerTo("rows-of 'test-list")).isEqualTo("""
                ["1 passed, 1 failed" "passed  tests/first.reb  it starts" \
                "FAILED  tests/first.reb:3  it adds: it is not true"]""");
        app.answerTo("choose-test 3");
        assertThat(app.answerTo("reduce [workbench/file workbench/line]")).isEqualTo("[%tests/first.reb 3]");
        assertThat(app.answerTo("length? debugger/breakpoints")).isEqualTo("0");
    }

    @Test
    @DisplayName("tests that could not be run say why in the list")
    void saysWhyNoneRan() {
        app.answerTo("press 'run-tests  end-tests-with 1 {the app has no tests^/}");

        assertThat(app.answerTo("rows-of 'test-list")).contains("the app has no tests");
    }

    @Test
    @DisplayName("ticked, the tests run on each save, and once more when a save came while they ran")
    void runsTheTestsOnASave() throws IOException {
        app.answerTo("watch-files");
        Files.writeString(mine.resolve("main.reb"), "Rebol [] a: 10");
        app.answerTo("watch-files");
        assertThat(app.answerTo("length? tests-started")).isEqualTo("0");

        app.answerTo("set-face face-of 'test-on-save true");
        Files.writeString(mine.resolve("main.reb"), "Rebol [] a: 100");
        app.answerTo("watch-files");
        assertThat(app.answerTo("length? tests-started")).isEqualTo("1");
        Files.writeString(mine.resolve("main.reb"), "Rebol [] a: 1000");
        app.answerTo("watch-files  end-tests-with 0 {}");

        assertThat(app.answerTo("length? tests-started")).isEqualTo("2");
    }

    @Test
    @DisplayName("the LLM is off until it is turned on, with everything it may do ticked, and each switch is passed on")
    void turnsTheLlmOn() {
        assertThat(app.answerTo("is-chosen 'let-llm")).isEqualTo("#(false)");
        assertThat(app.answerTo("list-abilities")).isEqualTo("""
                ["run" "debug" "code" "use" "test" "package"]""");

        app.answerTo("set-face face-of 'let-code false  press 'let-code");
        assertThat(app.answerTo("ai-started")).isEqualTo("[]");
        app.answerTo("set-face face-of 'let-llm true  press 'let-llm");
        assertThat(app.answerTo("equal? ai-started/1 reduce [{ai} {--on} {--only=run,debug,use,test,package} "
                + "to-local-file clean-path %mine/]")).isEqualTo("#(true)");

        app.answerTo("set-face face-of 'let-llm false  press 'let-llm");
        assertThat(app.answerTo("length? ai-started")).isEqualTo("1");
        app.answerTo("end-ai-with {AI is on for this app.^/}");

        assertThat(app.answerTo("ai-started/2/2")).isEqualTo("\"--off\"");
        assertThat(app.answerTo("mold rows-of 'llm-work")).contains("AI is on for this app.");
    }

    @ParameterizedTest
    @CsvSource({
            "tests-part, run-tests end-tests test-on-save test-list",
            "llm-part, let-llm let-run let-debug let-code let-use let-test let-package llm-work",
    })
    @DisplayName("the tests and the AI have all of their faces inside the room that the output has")
    void fitsItsRoom(String part, String faces) {
        app.answerTo("choose-part '" + part);

        assertThat(app.answerTo("""
                cut-off: copy []
                foreach name [%s] [
                    gob: get in face-of name 'gob
                    bottom: gob/size/y
                    while [not same? gob get in face-of 'under 'gob] [
                        bottom: bottom + gob/offset/y
                        gob: gob/parent
                    ]
                    if bottom > workbench/room/y [append cut-off name]
                ]
                cut-off""".formatted(faces))).isEqualTo("[]");
    }

    @Test
    @DisplayName("the switches show what is chosen in the app's folder, when it is opened and when it is changed")
    void showsWhatIsChosen() throws IOException {
        Files.createDirectories(mine.resolve(".jebol"));
        Files.writeString(mine.resolve(".jebol/ai.json"), """
                {"on":true,"allowed":["run"]}""");
        app.answerTo("watch-ai-settings");
        assertThat(app.answerTo("reduce [is-chosen 'let-llm list-abilities]")).isEqualTo("""
                [#(true) ["run"]]""");

        Files.writeString(mine.resolve(".jebol/ai.json"), """
                {"on":false,"allowed":["run","use"]}""");
        app.answerTo("open-app %mine/");

        assertThat(app.answerTo("reduce [is-chosen 'let-llm list-abilities]")).isEqualTo("""
                [#(false) ["run" "use"]]""");
    }

    @Test
    @DisplayName("with no app open, the switch goes back to off")
    void needsAnApp() {
        app.answerTo("workbench/folder: none  set-face face-of 'let-llm true  press 'let-llm");

        assertThat(app.answerTo("is-chosen 'let-llm")).isEqualTo("#(false)");
        assertThat(app.answerTo("ai-started")).isEqualTo("[]");
    }
}
