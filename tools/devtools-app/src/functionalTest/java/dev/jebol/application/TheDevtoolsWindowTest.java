package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheDevtoolsWindowTest {

    private static final String RECORD_COMMANDS = """
            started: copy []
            commands/java: %a-jdk/
            commands/tools: %jebol-devtools.jar
            commands/launch: func [job words] [
                append/only started words
                job/process: length? started
                job/look: does [copy ""]
                command: job
            ]
            end-process: func [pid] []
            end-command-with: func [status printed] [
                command/look: does compose [
                    command/process: none
                    command/ended: (status)
                    copy (printed)
                ]
                commands/poll
                settle
            ]
            said: does [get-face face-of 'notice]
            state: does [reduce [get-face face-of 'status  get-facet face-of 'status 'tone]]
            """;

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void openTheWindow() throws IOException {
        Path mine = Files.createDirectories(scratch.resolve("mine"));
        Files.writeString(mine.resolve("app.reb"), """
                title: "Mine"
                entry: %start.reb
                """);
        Files.writeString(mine.resolve("start.reb"), """
                Rebol []
                a: 1
                b: 2
                """);
        Files.createDirectories(mine.resolve("lib"));
        Files.writeString(mine.resolve("lib/more.reb"), "c: 3");
        Files.createDirectories(mine.resolve("build"));
        Files.writeString(mine.resolve("build/made.reb"), "d: 4");
        app = TheDevtoolsApp.copiedInto(scratch).openWindow();
        app.answerTo(RECORD_COMMANDS);
    }

    private void open(String folder) {
        app.answerTo("open-app clean-path %" + folder + "/  settle");
    }

    private void saveAndNotice() {
        app.answerTo("service/watch-files  settle  if workbench/files-changed? [show-saved-files settle]");
    }

    @Test
    @DisplayName("a folder with an app.reb is opened: its scripts are listed, but for what a build made, and its entry is shown")
    void aFolderIsOpened() {
        open("mine");

        assertThat(app.answerTo("mold/flat workbench/files")).contains("lib/more.reb").contains("start.reb")
                .doesNotContain("made.reb");
        assertThat(app.answerTo("workbench/file")).isEqualTo("%start.reb");
        assertThat(app.answerTo("pick workbench/source 2")).isEqualTo("\"a: 1\"");
        assertThat(app.answerTo("reduce [get-face face-of 'app-name workbench/page state]"))
                .isEqualTo("[\"Mine\" code [\"Not running\" idle]]");
    }

    @Test
    @DisplayName("a background app's pause appears only when the window returns to that app")
    void showsOnlyTheSelectedStop() throws IOException {
        Path other = Files.createDirectories(scratch.resolve("other"));
        Files.writeString(other.resolve("app.reb"), "title: {Other}");
        Files.writeString(other.resolve("main.reb"), "1 + 1");
        open("mine");
        app.answerTo("""
                press 'run  settle
                background: get in app-files/opened-at clean-path %mine/ 'debug
                background/connection: 'connected
                background/is-sending: true
                """);
        open("other");
        app.answerTo("""
                background/hear-event "stopped" make map! [reason "breakpoint"]
                response: decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"stackFrames":[{"id":1,"name":"main","source":{},"line":3}]}}
                }
                response/body/stackFrames/1/source/path: to-local-file clean-path %mine/start.reb
                background/receive response
                settle
                """);

        assertThat(app.answerTo("state")).isEqualTo("[\"Not running\" idle]");
        assertThat(app.answerTo("workbench/file")).isEqualTo("%main.reb");
        open("mine");
        assertThat(app.answerTo("state")).isEqualTo("[\"Paused at start.reb:3\" busy]");
        assertThat(app.answerTo("workbench/line")).isEqualTo("3");
        assertThat(app.answerTo("length? workbench/calls")).isEqualTo("1");
        open("other");
        assertThat(app.answerTo("workbench/calls")).isEqualTo("[]");
        assertThat(app.answerTo("workbench/line")).isEqualTo("_");
    }

    @ParameterizedTest
    @ValueSource(strings = {"source", "change-lines", "calls", "values", "output", "mcp-settings"})
    @DisplayName("the source, the changes, the calls, the values, the output and the MCP settings are in the fixed-width font")
    void codeIsInTheFixedWidthFont(String list) {
        assertThat(app.answerTo("""
                list-box: first select face-of '%s 'faces
                select font-font? get-facet list-box 'text-style 'name""".formatted(list)))
                .isEqualTo("\"courier new\"");
    }

    @Test
    @DisplayName("a folder with no app.reb is not opened, and the window says why")
    void aFolderThatIsNoAppIsRefused() throws IOException {
        Files.createDirectories(scratch.resolve("nothing"));

        open("nothing");

        assertThat(app.answerTo("said")).contains("There is no app.reb in");
        assertThat(app.answerTo("reduce [workbench/folder workbench/page]")).isEqualTo("[_ start]");
    }

    @Test
    @DisplayName("the app opened last is open again in the next window")
    void theLastAppIsOpenAgain() {
        open("mine");

        app.openWindowAgain();

        assertThat(app.answerTo("equal? workbench/folder clean-path %mine/")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("Run starts the dev tools' run with what is chosen, and shows the line that would be typed")
    void runStartsWhatIsChosen() {
        open("mine");
        app.answerTo("""
                set-face face-of 'run-place 4
                do-face face-of 'run-place
                set-face face-of 'run-device "Pixel 7"
                press 'run-next
                settle
                """);

        assertThat(app.answerTo("equal? started/1 reduce "
                + "[{run} {--android} {--device} {Pixel 7} {--debug-port} {0} to-local-file clean-path %mine/]"))
                .isEqualTo("#(true)");
        assertThat(app.answerTo("mold workbench/printed")).contains("java -jar jebol-devtools.jar run --android");
    }

    @Test
    @DisplayName("Make packages starts the dev tools' package with the platforms that are ticked")
    void packageStartsWhatIsTicked() {
        open("mine");
        app.answerTo("""
                foreach box package-boxes [set-face face-of box false]
                foreach box [for-linux for-web as-release] [set-face face-of box true]
                press 'package
                settle
                """);

        assertThat(app.answerTo("equal? started/1 reduce "
                + "[{package} {--linux} {--web} {--release} to-local-file clean-path %mine/]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a run and a package can overlap, a second package is refused and Stop ends only the run")
    void runAndPackageOverlap() {
        open("mine");
        app.answerTo("press 'run  settle  press 'package  settle  press 'package  settle");

        assertThat(app.answerTo("length? started")).isEqualTo("2");
        assertThat(app.answerTo("said")).contains("already");
        assertThat(app.answerTo("""
                press 'stop  settle
                collect [foreach job commands/active [keep job/kind]]
                """)).isEqualTo("[package]");
    }

    @Test
    @DisplayName("a package that ends after another app was opened says nothing in that app")
    void aLateAnswerBelongsToThePreviousApp() throws IOException {
        Files.writeString(Files.createDirectory(scratch.resolve("other")).resolve("app.reb"), "title: {Other}");
        open("mine");
        app.answerTo("press 'package  settle");
        open("other");

        app.answerTo("end-command-with 0 {}");

        assertThat(app.answerTo("reduce [said state]")).isEqualTo("[\"\" [\"Not running\" idle]]");
    }

    @Test
    @DisplayName("what a command prints is shown in whole lines, without a terminal's colours, and long lines are broken")
    void whatIsPrintedIsShown() {
        open("mine");
        app.answerTo("""
                press 'run
                settle
                clear workbench/printed
                append workbench/printed copy ""
                pieces: copy ["^(esc)[93mone^(esc)[0m^/tw" "o^/"]
                append pieces join append/dup copy "" "x" 900 "^/"
                command/look: does [any [take pieces copy ""]]
                loop 3 [commands/poll settle]
                """);

        assertThat(app.answerTo("copy/part workbench/printed 2")).isEqualTo("""
                ["one" "two"]""");
        assertThat(app.answerTo("length? wrap-line pick workbench/printed 3 100")).isEqualTo("9");
    }

    @Test
    @DisplayName("a run that ends with anything but zero is said to have failed and why, and one that ends with zero is done")
    void aFailureIsSaid() {
        open("mine");
        app.answerTo("""
                press 'run
                settle
                end-command-with 1 {started^/** Script error: foo has no value^/** Near: foo^/}
                """);
        assertThat(app.answerTo("state")).isEqualTo("[\"Failed: Script error: foo has no value\" bad]");

        app.answerTo("press 'run  settle  end-command-with 1 {the port is in use^/}");
        assertThat(app.answerTo("state")).isEqualTo("[\"Failed: the port is in use\" bad]");

        app.answerTo("press 'run  settle  end-command-with 0 {}");
        assertThat(app.answerTo("state")).isEqualTo("[\"Done\" idle]");
    }

    @Test
    @DisplayName("Create app starts the dev tools with the folder, the title and the platforms of the form")
    void newStartsWhatIsAsked() {
        app.answerTo("""
                set-face face-of 'new-place to-local-file clean-path %fresh/
                set-face face-of 'new-title "Fresh Notes"
                set-face face-of 'new-mac false
                set-face face-of 'new-android true
                press 'make-it
                settle
                """);

        assertThat(app.answerTo("equal? started/1 reduce [{new} to-local-file clean-path %fresh/ {--title} {Fresh Notes} "
                + "{--linux} {--windows} {--android}]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("with no folder or no platform, Create app starts nothing and says what is missing")
    void newSaysWhatIsMissing() {
        assertThat(app.answerTo("press 'make-it  said")).contains("Say which folder");

        app.answerTo("""
                set-face face-of 'new-place to-local-file clean-path %fresh/
                foreach box new-platform-boxes [set-face face-of box false]
                press 'make-it
                """);

        assertThat(app.answerTo("said")).contains("Tick at least one platform");
        assertThat(app.answerTo("started")).isEqualTo("[]");
    }

    @Test
    @DisplayName("a new app is open as soon as it is written, and what to do next is offered")
    void aNewAppIsOpened() {
        app.answerTo("""
                set-face face-of 'new-place to-local-file clean-path %mine/
                press 'make-it
                settle
                end-command-with 0 {}
                """);

        assertThat(app.answerTo("reduce [equal? workbench/folder clean-path %mine/  workbench/page "
                + "get-face face-of 'created-title]")).isEqualTo("[#(true) start \"Mine is ready\"]");
    }

    @Test
    @DisplayName("closing the main window while a dialog is open ends the program")
    void closingTheMainWindowIsEnough() {
        app.answerTo("press 'open-folder  unview workbench/window  take-turn");

        assertThat(app.answerTo("workbench/is-open")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("clicking a line marks it to be stopped at, clicking it again takes the mark away, and marks last between windows")
    void clickingALineMarksIt() {
        open("mine");
        app.answerTo("click-line 2  settle");
        assertThat(app.answerTo("mark-line 2")).isEqualTo("\"○ \"");
        assertThat(app.answerTo("length? settings/breakpoints")).isEqualTo("1");

        app.openWindowAgain();
        assertThat(app.answerTo("mark-line 2")).isEqualTo("\"○ \"");

        app.answerTo("click-line 2  settle");
        assertThat(app.answerTo("mark-line 2")).isEqualTo("\"  \"");
    }

    @Test
    @DisplayName("a script saved while the window is open is shown as it is now and its marks are kept")
    void aSavedScriptIsShown() throws IOException {
        open("mine");
        app.answerTo("click-line 2  settle  press 'run  settle");
        Files.writeString(scratch.resolve("mine/start.reb"), """
                Rebol []
                a: 100
                b: 2
                c: 3
                """);

        saveAndNotice();

        assertThat(app.answerTo("pick workbench/source 2")).isEqualTo("\"a: 100\"");
        assertThat(app.answerTo("mark-line 2")).isEqualTo("\"○ \"");
    }

    @Test
    @DisplayName("a script added to the app's folder is in the list, and one deleted is not")
    void aScriptAddedIsListed() throws IOException {
        open("mine");
        Files.writeString(scratch.resolve("mine/new.reb"), "e: 5");
        Files.delete(scratch.resolve("mine/lib/more.reb"));

        saveAndNotice();

        assertThat(app.answerTo("mold workbench/files")).contains("new.reb").doesNotContain("more.reb");
        assertThat(app.answerTo("workbench/file")).isEqualTo("%start.reb");
    }

    @Test
    @DisplayName("the window clears its source when all the scripts disappear")
    void clearsDeletedSource() throws IOException {
        open("mine");
        Path mine = scratch.resolve("mine");
        Files.delete(mine.resolve("start.reb"));
        Files.delete(mine.resolve("app.reb"));
        Files.delete(mine.resolve("lib/more.reb"));

        saveAndNotice();

        assertThat(app.answerTo("all [empty? workbench/files none? workbench/file empty? workbench/source]"))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the window lists an LLM joining and leaving and clears the list when another app is opened")
    void showsWhoWorksOnThisApp() throws IOException {
        Files.createDirectories(scratch.resolve("mine/.jebol"));
        Files.writeString(scratch.resolve("mine/.jebol/ai.json"), """
                {"on":true,"allowed":["run"]}""");
        Files.writeString(Files.createDirectory(scratch.resolve("other")).resolve("app.reb"), "title: {Other}");
        open("mine");
        app.answerTo("""
                helper: service/connect/llm "Helper" [] func [message] []
                service/take-message helper mold reduce [1 'open-app clean-path %mine/]
                service/take-message helper "[2 leave-app]"
                settle
                """);
        assertThat(app.answerTo("mold workbench/ai-work")).contains("Helper connected", "Helper disconnected");

        open("other");

        assertThat(app.answerTo("mold workbench/ai-work")).doesNotContain("Helper");
    }

    @Test
    @DisplayName("AI is off until it is allowed, with everything it may do ticked, and each choice is passed on")
    void turnsTheLlmOn() {
        app.answerTo("""
                ai-started: copy []
                commands/launch: func [job words] [
                    append/only ai-started words
                    job/process: none
                    job/ended: none
                    job/look: does [ai-command/ended: 0  copy ""]
                ]
                """);
        open("mine");
        assertThat(app.answerTo("reduce [workbench/ai-enabled? list-abilities]")).isEqualTo("""
                [#(false) ["run" "debug" "code" "use" "test" "package"]]""");

        app.answerTo("set-face face-of 'let-code false  press 'let-code  settle");
        assertThat(app.answerTo("ai-started")).isEqualTo("[]");

        app.answerTo("press 'allow-ai  settle");
        assertThat(app.answerTo("equal? ai-started/1 reduce [{ai} {--on} {--only=run,debug,use,test,package} "
                + "to-local-file clean-path %mine/]")).isEqualTo("#(true)");

        app.answerTo("llm-access/poll  settle  set-face face-of 'let-llm false  press 'let-llm  settle");
        assertThat(app.answerTo("ai-started/2/2")).isEqualTo("\"--off\"");
    }

    @Test
    @DisplayName("the switches show what is chosen in the app's folder, when it is opened and when it is changed")
    void showsWhatIsChosen() throws IOException {
        Path choices = Files.createDirectories(scratch.resolve("mine/.jebol")).resolve("ai.json");
        Files.writeString(choices, """
                {"on":true,"allowed":["run"]}""");
        open("mine");
        assertThat(app.answerTo("reduce [is-chosen 'let-llm list-abilities]")).isEqualTo("""
                [#(true) ["run"]]""");

        Files.writeString(choices, """
                {"on":true,"allowed":["run","use"]}""");
        saveAndNotice();
        assertThat(app.answerTo("reduce [is-chosen 'let-llm list-abilities]")).isEqualTo("""
                [#(true) ["run" "use"]]""");

        Files.writeString(choices, """
                {"on":false,"allowed":["run","use"]}""");
        saveAndNotice();
        assertThat(app.answerTo("reduce [is-chosen 'let-llm workbench/ai-enabled?]")).isEqualTo("[#(false) #(false)]");
    }

    @Test
    @DisplayName("closing the window ends the program")
    void closingTheWindowEndsIt() {
        assertThat(app.answerTo("unview workbench/window  take-turn  workbench/is-open")).isEqualTo("#(false)");
    }
}
