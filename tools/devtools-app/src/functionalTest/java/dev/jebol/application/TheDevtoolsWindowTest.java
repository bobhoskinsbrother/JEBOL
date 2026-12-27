package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheDevtoolsWindowTest {

    private static final String RECORD_COMMANDS = """
            started: copy []
            workbench/java: %a-jdk/
            workbench/tools: %jebol-devtools.jar
            commands/launch: func [job words] [
                append/only started words
                job/process: length? started
                job/look: does [copy ""]
                command: job
            ]
            end-process: func [pid] []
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

    @Test
    @DisplayName("a folder with an app.reb is opened: its scripts are listed, but for what a build made, and its entry is shown")
    void aFolderIsOpened() {
        assertThat(app.answerTo("open-app %mine/")).isEqualTo("#(true)");

        assertThat(app.answerTo("mold/flat workbench/files")).contains("lib/more.reb").contains("start.reb")
                .doesNotContain("made.reb");
        assertThat(app.answerTo("workbench/file")).isEqualTo("%start.reb");
        assertThat(app.answerTo("pick workbench/source 2")).isEqualTo("\"a: 1\"");
    }

    @Test
    @DisplayName("a background app's pause appears only when the window returns to that app")
    void showsOnlyTheSelectedStop() throws IOException {
        Path other = Files.createDirectories(scratch.resolve("other"));
        Files.writeString(other.resolve("app.reb"), "title: {Other}");
        Files.writeString(other.resolve("main.reb"), "1 + 1");
        app.answerTo("""
                open-app %mine/
                press 'run
                background: debugger
                background/connection: 'connected
                background/is-sending: true
                open-app %other/
                background/hear-event "stopped" make map! [reason "breakpoint"]
                response: decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"stackFrames":[{"id":1,"name":"main","source":{},"line":3}]}}
                }
                response/body/stackFrames/1/source/path: to-local-file clean-path %mine/start.reb
                background/receive response
                """);

        assertThat(app.answerTo("get-face face-of 'status")).contains("Ready");
        assertThat(app.answerTo("workbench/file")).isEqualTo("%main.reb");
        assertThat(app.answerTo("open-app %mine/")).isEqualTo("#(true)");
        assertThat(app.answerTo("get-face face-of 'status")).contains("Stopped: breakpoint");
        assertThat(app.answerTo("workbench/line")).isEqualTo("3");
        assertThat(app.answerTo("length? workbench/calls")).isEqualTo("1");
        app.answerTo("open-app %other/");
        assertThat(app.answerTo("workbench/calls")).isEqualTo("[]");
        assertThat(app.answerTo("workbench/line")).isEqualTo("_");
    }

    @Test
    @DisplayName("the window opens and reads the selected script through its service connection")
    void theWindowUsesTheService() {
        assertThat(app.answerTo("""
                requests: copy []
                original: :service/take-message
                service/take-message: func [client text /local request] [
                    request: messages/read-message text
                    append/only requests next request
                    either request/2 = 'read-file [
                        client/send reduce [request/1 'succeeded 'text "from the service"]
                    ] [
                        original client text
                    ]
                ]
                open-app %mine/
                all [
                    equal? first requests reduce ['open-app clean-path %mine/]
                    equal? second requests [read-file %start.reb]
                    equal? workbench/source ["from the service"]
                ]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the source, the calls, the values and the output are in the fixed-width font")
    void codeIsInTheFixedWidthFont() {
        for (String list : List.of("source", "calls", "values", "output")) {
            assertThat(app.answerTo("""
                    list-box: first select face-of '%s 'faces
                    select font-font? get-facet list-box 'text-style 'name""".formatted(list)))
                    .as(list).isEqualTo("\"courier new\"");
        }
    }

    @Test
    @DisplayName("a folder with no app.reb is not opened, and the user is told why")
    void aFolderThatIsNoAppIsRefused() throws IOException {
        Files.createDirectories(scratch.resolve("nothing"));

        assertThat(app.answerTo("open-app %nothing/")).isEqualTo("#(false)");
        assertThat(app.answerTo("asked-of-user")).contains("There is no app.reb in");
        assertThat(app.answerTo("workbench/folder")).isEqualTo("_");
    }

    @Test
    @DisplayName("the app opened last is open again in the next window")
    void theLastAppIsOpenAgain() {
        app.answerTo("open-app %mine/");

        assertThat(app.answerTo("""
                unview workbench/window
                do %window.reb
                open-window none
                equal? workbench/folder clean-path %mine/
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("Run starts the dev tools' run with what is chosen, and shows the line that would be typed")
    void runStartsWhatIsChosen() {
        app.answerTo("""
                open-app %mine/
                set-face face-of 'in-window false
                set-face face-of 'on-android true
                set-face face-of 'device "Pixel 7"
                press 'run
                """);

        assertThat(app.answerTo("equal? started/1 reduce "
                + "[{run} {--android} {--device} {Pixel 7} {--debug-port} {0} to-local-file clean-path %mine/]"))
                .isEqualTo("#(true)");
        assertThat(app.answerTo("mold workbench/printed")).contains("java -jar jebol-devtools.jar run --android");
    }

    @Test
    @DisplayName("Package starts the dev tools' package with the platforms that are ticked")
    void packageStartsWhatIsTicked() {
        app.answerTo("""
                open-app %mine/
                set-face face-of 'for-linux true
                set-face face-of 'for-web true
                set-face face-of 'as-release true
                press 'package
                """);

        assertThat(app.answerTo("equal? started/1 reduce "
                + "[{package} {--linux} {--web} {--release} to-local-file clean-path %mine/]")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("with no app open, Run and Package start nothing and say so")
    void nothingRunsWithNoAppOpen() {
        app.answerTo("press 'run press 'package");

        assertThat(app.answerTo("started")).isEqualTo("[]");
        assertThat(app.answerTo("length? asked-of-user")).isEqualTo("2");
    }

    @Test
    @DisplayName("Run and Package can overlap, a second Package is refused and Stop ends only the run")
    void runAndPackageOverlap() {
        app.answerTo("""
                open-app %mine/  press 'run  press 'package  press 'package
                """);
        assertThat(app.answerTo("length? started")).isEqualTo("2");
        assertThat(app.answerTo("asked-of-user")).contains("already");
        assertThat(app.answerTo("""
                press 'stop
                length? commands/active
                """)).isEqualTo("1");
    }

    @Test
    @DisplayName("finishing a package after switching apps leaves the new app's status alone")
    void aLateAnswerBelongsToThePreviousApp() throws IOException {
        Files.writeString(Files.createDirectory(scratch.resolve("other")).resolve("app.reb"), "title: {Other}");
        assertThat(app.answerTo("""
                open-app %mine/
                press 'package
                open-app %other/
                command/look: does [command/process: none command/ended: 0 copy ""]
                commands/poll
                get-face face-of 'status
                """)).contains("Ready");
    }

    @Test
    @DisplayName("what a command prints is shown in whole lines, without a terminal's colours, and long lines are broken")
    void whatIsPrintedIsShown() {
        app.answerTo("""
                open-app %mine/
                press 'run
                clear workbench/printed
                append workbench/printed copy ""
                pieces: copy ["^(esc)[93mone^(esc)[0m^/tw" "o^/"]
                append pieces join append/dup copy "" "x" 900 "^/"
                command/look: does [any [take pieces copy ""]]
                loop 3 [commands/poll]
                """);

        assertThat(app.answerTo("copy/part workbench/printed 2")).isEqualTo("""
                ["one" "two"]""");
        assertThat(app.answerTo("length? wrap-line pick workbench/printed 3 100")).isEqualTo("9");
    }

    @Test
    @DisplayName("a command that ends with anything but zero is said to have failed, and one that ends with zero is done")
    void aFailureIsSaid() {
        app.answerTo("""
                open-app %mine/
                press 'run
                command/look: does [command/process: none command/ended: 1 copy {}]
                commands/poll
                """);
        assertThat(app.answerTo("get-face face-of 'status")).contains("Failed");

        app.answerTo("""
                press 'run
                command/look: does [command/process: none command/ended: 0 copy {}]
                commands/poll
                """);
        assertThat(app.answerTo("get-face face-of 'status")).contains("Done");
    }

    @Test
    @DisplayName("New asks for a folder, a title, an id and the platforms, and Make it starts the dev tools with them")
    void newStartsWhatIsAsked() {
        app.answerTo("""
                press 'new-app
                set-face in-dialog 'new-place to-local-file clean-path %fresh/
                set-face in-dialog 'new-title "Fresh Notes"
                set-face in-dialog 'new-id "com.example.fresh"
                set-face in-dialog 'new-mac false
                set-face in-dialog 'new-android true
                do-face in-dialog 'make-it
                """);

        assertThat(app.answerTo("equal? started/1 reduce [{new} to-local-file clean-path %fresh/ {--title} {Fresh Notes} "
                + "{--id} {com.example.fresh} {--linux} {--windows} {--android}]")).isEqualTo("#(true)");
        assertThat(app.answerTo("workbench/dialog")).isEqualTo("_");
    }

    @Test
    @DisplayName("with no folder or no platform, Make it starts nothing, says what is missing and stays open")
    void newSaysWhatIsMissing() {
        app.answerTo("press 'new-app  do-face in-dialog 'make-it");
        assertThat(app.answerTo("asked-of-user")).contains("Say which folder");

        app.answerTo("""
                set-face in-dialog 'new-place to-local-file clean-path %fresh/
                foreach box new-platform-boxes [set-face in-dialog box false]
                do-face in-dialog 'make-it
                """);

        assertThat(app.answerTo("asked-of-user")).contains("Tick at least one platform");
        assertThat(app.answerTo("started")).isEqualTo("[]");
        assertThat(app.answerTo("is-shown workbench/dialog")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("closing the main window while New is open ends the program")
    void closingTheMainWindowIsEnough() {
        app.answerTo("press 'new-app  unview workbench/window  take-turn");

        assertThat(app.answerTo("workbench/is-open")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("a new app is open as soon as it is written")
    void aNewAppIsOpened() {
        app.answerTo("""
                start-new clean-path %mine/ "Mine" "com.example.mine" ["--linux"]
                command/look: does [command/process: none command/ended: 0 copy ""]
                commands/poll
                """);

        assertThat(app.answerTo("equal? workbench/folder clean-path %mine/")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("clicking a line marks it to be stopped at, clicking it again takes the mark away, and marks last between windows")
    void clickingALineMarksIt() {
        app.answerTo("open-app %mine/  click-line 2");
        assertThat(app.answerTo("mark-line 2")).isEqualTo("#\"*\"");
        assertThat(app.answerTo("length? settings/breakpoints")).isEqualTo("1");

        app.answerTo("unview workbench/window  do %window.reb  open-window none");
        assertThat(app.answerTo("mark-line 2")).isEqualTo("#\"*\"");

        app.answerTo("click-line 2");
        assertThat(app.answerTo("digit-wide-space = mark-line 2")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a condition or a message is set on the line that was clicked, and its mark says so")
    void aConditionIsSet() {
        app.answerTo("""
                open-app %mine/
                click-line 3
                set-face face-of 'condition "a > 1"
                press 'describe
                """);

        assertThat(app.answerTo("mark-line 3")).isEqualTo("#\"+\"");
        assertThat(app.answerTo("debugger/breakpoints/5")).isEqualTo("\"a > 1\"");
    }

    @Test
    @DisplayName("a script saved while the window is open is shown as it is now and its marks are kept")
    void aSavedScriptIsShown() throws IOException {
        app.answerTo("open-app %mine/  click-line 2  press 'run  watch-files");
        Files.writeString(scratch.resolve("mine/start.reb"), """
                Rebol []
                a: 100
                b: 2
                c: 3
                """);

        app.answerTo("watch-files");

        assertThat(app.answerTo("pick workbench/source 2")).isEqualTo("\"a: 100\"");
        assertThat(app.answerTo("mark-line 2")).isEqualTo("#\"*\"");
    }

    @Test
    @DisplayName("a script added to the app's folder is in the list, and one deleted is not")
    void aScriptAddedIsListed() throws IOException {
        app.answerTo("open-app %mine/  watch-files");
        Files.writeString(scratch.resolve("mine/new.reb"), "e: 5");
        Files.delete(scratch.resolve("mine/lib/more.reb"));

        app.answerTo("watch-files");

        assertThat(app.answerTo("mold workbench/files")).contains("new.reb").doesNotContain("more.reb");
        assertThat(app.answerTo("workbench/file")).isEqualTo("%start.reb");
    }

    @Test
    @DisplayName("the window clears its source when all the scripts disappear")
    void clearsDeletedSource() throws IOException {
        app.answerTo("""
                open-app %mine/
                """);
        Path mine = scratch.resolve("mine");
        Files.delete(mine.resolve("start.reb"));
        Files.delete(mine.resolve("app.reb"));
        Files.delete(mine.resolve("lib/more.reb"));
        assertThat(app.answerTo("""
                watch-files
                all [empty? workbench/files none? workbench/file empty? workbench/source]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("closing the window ends the program")
    void closingTheWindowEndsIt() {
        assertThat(app.answerTo("unview workbench/window  take-turn  workbench/is-open")).isEqualTo("#(false)");
    }
}
