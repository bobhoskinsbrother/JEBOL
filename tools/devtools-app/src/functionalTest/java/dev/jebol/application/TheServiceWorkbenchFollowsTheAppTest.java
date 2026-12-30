package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheServiceWorkbenchFollowsTheAppTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void startWorkbench() {
        app = TheDevtoolsApp.copiedInto(scratch);
        app.answerTo("system/options/data: %/data/");
        app.load("window.reb");
        assertThat(app.answerTo("""
                open-window/browser none
                requests: copy []
                owner-link/lost?: false
                owner-link/send: func [request] [append/only requests request true]
                true
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("Start shows the service's recent apps and the inline New form while no app is open")
    void startsWithTheRecentAppsAndNewForm() {
        assertThat(app.answerTo("""
                receive-message [recent-apps [[%/apps/notes/ "My notes"]]]
                tabs: first select face-of 'tab-strip 'faces
                reduce [
                    workbench/page
                    length? tabs/faces
                    same? workbench/pages/start first select face-of 'tab-body 'faces
                    object? face-of 'new-title
                    get-facet first select face-of 'recent 'faces 'contents
                ]
                """)).contains("[start 1 #(true) #(true)", "My notes", "/apps/notes/");
    }

    @Test
    @DisplayName("the Start form waits for the service, preserves a refused choice and offers both ways to work after creation")
    void submitsTheStartFormOnceAndOpensTheApp() {
        assertThat(app.answerTo("""
                press 'make-it
                reduce [empty? requests get-face face-of 'status]
                """)).contains("#(true)", "folder");
        assertThat(app.answerTo("""
                set-face face-of 'new-place "/apps/new-notes/"
                set-face face-of 'new-title "New notes"
                press 'make-it
                press 'make-it
                requests
                """)).isEqualTo("""
                [[1 create-app %/apps/new-notes/ platforms [linux mac windows] title "New notes"]]""");
        assertThat(app.answerTo("""
                receive-message [1 failed reason "That folder is already in use."]
                reduce [workbench/page get-face face-of 'new-place get-face face-of 'status]
                """)).isEqualTo("""
                [start "/apps/new-notes/" "That folder is already in use."]""");
        assertThat(app.answerTo("""
                press 'make-it
                receive-message [2 succeeded %/apps/new-notes/]
                receive-message [current-app %/apps/new-notes/ title "New notes" entry %main.reb platforms [linux]]
                receive-message [3 succeeded]
                pane: first select face-of 'new-app-content 'faces
                reduce [workbench/page workbench/folder object? select pane/names 'build-it object? select pane/names 'write-it]
                """)).isEqualTo("[start %/apps/new-notes/ #(true) #(true)]");
        assertThat(app.answerTo("press 'build-it  workbench/page")).isEqualTo("ai");
    }

    @Test
    @DisplayName("the workbench shows a shared run's output and asks the service to stop it")
    void showsTheRunOwnedByTheService() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [app-state running place window]
                receive-message [app-output-printed "Ready for notes^/"]
                press 'stop
                reduce [workbench/running? workbench/printed requests]
                """)).contains("#(true)", "Ready for notes", "[1 stop-app]").containsOnlyOnce("Ready for notes");
        assertThat(app.answerTo("""
                receive-message [app-state ended reason "Stopped"]
                reduce [workbench/running? get-face face-of 'status]
                """)).isEqualTo("[#(false) \"Stopped\"]");
    }

    @Test
    @DisplayName("the New folder picker reads the service's folders and fills the form without opening an app")
    void choosesAFolderOnTheServiceMachine() {
        assertThat(app.answerTo("""
                press 'choose-place
                receive-message [1 succeeded [[%apps/] [%private/]]]
                choose-server-folder 1
                do-face in-dialog 'use-folder
                reduce [requests get-face face-of 'new-place workbench/folder workbench/dialog]
                """)).isEqualTo("""
                [[[1 list-dir %/]] "/apps/" _ _]""");
    }

    @Test
    @DisplayName("the AI tab uses the service's permissions and a pause brings Code and debug forward")
    void showsTheAiSwitchAndFollowsAPause() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [llm-permissions [run test]]
                press 'ai-tab
                receive-message [action-performed by "Claude Code" description "Ran the tests"]
                permission-pane: first select face-of 'permission-content 'faces
                tabs: first select face-of 'tab-strip 'faces
                reduce [
                    workbench/page
                    length? tabs/faces
                    is-chosen 'let-llm
                    is-chosen 'let-test
                    none? select any [select permission-pane 'names []] 'let-test
                    get-facet first select face-of 'llm-work 'faces 'contents
                ]
                """)).contains("[ai 4 #(true) #(true) #(true)", "Ran the tests");
        assertThat(app.answerTo("""
                set-face face-of 'permission-toggle true
                press 'permission-toggle
                pane: first select face-of 'permission-content 'faces
                object? select pane/names 'let-test
                """)).isEqualTo("#(true)");
        assertThat(app.answerTo("""
                set-face face-of 'let-llm false
                press 'let-llm
                receive-message [app-state paused %main.reb 12 reason breakpoint]
                reduce [requests/1 workbench/page]
                """)).isEqualTo("[[1 block-llm] code]");
    }

    @Test
    @DisplayName("Package shows the app's platforms, current metadata checks and files made by the service")
    void showsThePackageCheckAndFilesForThisApp() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux web]]
                press 'package-tab
                reduce [workbench/page is-chosen 'for-linux is-chosen 'for-web is-chosen 'for-mac requests]
                """)).isEqualTo("[package #(true) #(true) #(false) [[1 check-package]]]");
        assertThat(app.answerTo("""
                receive-message [1 failed reason "title is missing^/version is missing"]
                rows: func [name] [get-facet first select face-of name 'faces 'contents]
                rows 'package-checks
                """)).contains("title is missing", "version is missing");
        assertThat(app.answerTo("""
                receive-message [file-saved %app.reb]
                receive-message [file-saved %app.reb]
                receive-message [3 succeeded text "app.reb is ready to package."]
                receive-message [2 failed reason "Previous metadata problem"]
                receive-message [packaging-started]
                receive-message [package-created linux %build/jebol/linux/notes.deb]
                receive-message [package-created linux %build/jebol/linux/notes.deb]
                receive-message [package-created web %build/jebol/web/site/]
                receive-message [packaging-finished]
                reduce [rows 'package-checks rows 'package-files length? rows 'package-files]
                """)).contains("app.reb is ready to package.", "notes.deb", "web/site/", " 2]")
                .doesNotContain("Previous metadata problem");
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/other/ title "Another app" entry %main.reb platforms [mac]]
                reduce [is-chosen 'for-linux is-chosen 'for-mac rows 'package-files]
                """)).startsWith("[#(false) #(true)").doesNotContain("notes.deb", "web/site/");
    }

    @Test
    @DisplayName("the source view colours REBOL syntax and keeps incomplete source as text without evaluating it")
    void showsColouredSourceWithoutEvaluatingIt() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [script-files [%main.reb]]
                press 'code-tab
                choose-file 1
                colouring-ran?: false
                receive-message compose/deep [
                    1 succeeded text (
                        ajoin [
                            "Rebol []" newline
                            "name: {one; inside" newline
                            "two} ; a comment" newline
                            {print "a; b" 42} newline
                            {value: #(object! [changed: (colouring-ran?: true)])} newline
                            {"unfinished} newline
                            "print 1"
                        ]
                    )
                ]
                rows: get-facet first select face-of 'source 'faces 'contents
                colour-of: func [row text /local found] [
                    if all [found: find/case row text not head? found] [first back found]
                ]
                row-text: func [row] [
                    rejoin collect [foreach [colour text] skip row 2 [keep text]]
                ]
                reduce [
                    colouring-ran?
                    all [
                        block? rows/1
                        tuple? string-colour: colour-of rows/2 "{one; inside"
                        string-colour = colour-of rows/3 "two}"
                        string-colour = colour-of rows/4 {"a; b"}
                        string-colour <> colour-of rows/3 "; a comment"
                        string-colour <> colour-of rows/4 "42"
                        string-colour <> colour-of rows/2 "name:"
                        (row-text rows/6) = {"unfinished}
                        (row-text rows/7) = "print 1"
                        true
                    ]
                ]
                """)).isEqualTo("[#(false) #(true)]");
    }

    @Test
    @DisplayName("the source gutter shows distinct dots for pending, verified, and conditional breakpoints")
    void distinguishesBreakpointDotsAtTheirLines() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [script-files [%main.reb]]
                press 'code-tab
                choose-file 1
                receive-message [1 succeeded text "Rebol []^/print 1^/print 2"]
                receive-message [breakpoints [
                    [%main.reb 1 pending]
                    [%main.reb 2 verified]
                    [%main.reb 3 verified condition "true"]
                ]]
                get-facet first select face-of 'source 'faces 'contents
                """)).contains("○", "●", "◉");
    }

    @Test
    @DisplayName("a shared pause selects the reported line and shows controls until the app goes on")
    void showsTheReportedLineOnlyWithCurrentPauseTools() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [script-files [%main.reb %lib/store.reb]]
                press 'ai-tab
                empty? select first select face-of 'pause-tools 'faces 'faces
                """)).isEqualTo("#(true)");
        assertThat(app.answerTo("""
                receive-message [app-state paused %lib/store.reb 2 reason breakpoint]
                receive-message [1 succeeded text "Rebol []^/print {saved}"]
                reduce [
                    workbench/page workbench/file workbench/line
                    get-face face-of 'status
                    same? workbench/parts/paused-tools first select face-of 'pause-tools 'faces
                    requests
                ]
                """)).isEqualTo("""
                [code %lib/store.reb 2 "Paused at lib/store.reb:2" #(true) [[1 read-file %lib/store.reb] [2 list-calls]]]""");
        assertThat(app.answerTo("""
                receive-message [app-state running place window]
                receive-message [2 succeeded [[1 "save" %lib/store.reb 2]]]
                reduce [
                    workbench/page workbench/file
                    empty? workbench/calls
                    empty? select first select face-of 'pause-tools 'faces 'faces
                    length? requests
                ]
                """)).isEqualTo("[code %lib/store.reb #(true) #(true) 2]");
    }

    @Test
    @DisplayName("debugger function keys send the same requests as their buttons only while the app is paused")
    void functionKeysDriveThePausedApp() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [script-files [%main.reb]]
                receive-message [app-state paused %main.reb 2 reason breakpoint]
                receive-message [1 succeeded text "Rebol []^/print 1"]
                press-debug-key: func [key] [
                    workbench/window/data/handler/do-event make event! compose [
                        type: 'control code: (index? find system/catalog/event-keys key) window: (workbench/window)
                    ]
                ]
                clear requests
                foreach key [f5 f10 f11 f9 f8] [press-debug-key key]
                requests
                """)).isEqualTo("""
                [[3 resume] [4 step-over] [5 step-into] [6 step-out] [7 run-to-line %main.reb 2]]""");
        assertThat(app.answerTo("""
                receive-message [app-state running place window]
                clear requests
                foreach key [f5 f10 f11 f9 f8] [press-debug-key key]
                requests
                """)).isEqualTo("[]");
    }

    @Test
    @DisplayName("the workbench shows the reported error when it pauses on an exception")
    void showsTheReasonForAnErrorPause() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [app-state paused %main.reb 2 reason error "Cannot divide by zero."]
                reduce [get-face face-of 'status workbench/printed]
                """)).contains("Paused at main.reb:2", "Cannot divide by zero.");
    }

    @Test
    @DisplayName("the browser copies the selected service file's path even when an older source reply arrives last")
    void copiesTheLatestSelectedPath() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [script-files [%main.reb %lib/store.reb]]
                press 'code-tab
                choose-file 1
                choose-file 2
                receive-message [2 succeeded text "newer"]
                receive-message [1 succeeded text "older"]
                reduce [workbench/file workbench/source]
                """)).isEqualTo("""
                [%lib/store.reb ["newer"]]""");
        assertThat(app.answerTo("""
                copied: none
                copy-workbench-text: func [text] [copied: text]
                press 'hand-off-source
                reduce [copied length? requests]
                """)).isEqualTo("""
                ["/apps/notes/lib/store.reb" 2]""");
    }

    @Test
    @DisplayName("a breakpoint editor keeps its file and line when the selection changes and preserves a refused condition")
    void editsTheBreakpointAtTheLineItOpenedOn() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                receive-message [script-files [%main.reb %lib/store.reb]]
                receive-message [app-state paused %main.reb 2 reason breakpoint]
                receive-message [1 succeeded text "Rebol []^/print count"]
                receive-message [breakpoints [[%main.reb 2 verified condition "count > 0" message "saved"]]]
                press 'edit-breakpoint
                reduce [
                    get-face in-dialog 'breakpoint-heading
                    get-face in-dialog 'breakpoint-condition
                    get-face in-dialog 'breakpoint-message
                ]
                """)).isEqualTo("""
                ["Breakpoint at main.reb:2" "count > 0" "saved"]""");

        assertThat(app.answerTo("""
                choose-file 2
                set-face in-dialog 'breakpoint-condition "count > 1"
                do-face in-dialog 'save-breakpoint
                do-face in-dialog 'save-breakpoint
                reduce [length? requests last requests]
                """)).isEqualTo("""
                [4 [4 set-breakpoint %main.reb 2 condition "count > 1" message "saved"]]""");

        assertThat(app.answerTo("""
                receive-message [4 failed reason "The debugger refused that condition."]
                reduce [
                    get-face in-dialog 'breakpoint-status
                    get-face in-dialog 'breakpoint-condition
                ]
                """)).isEqualTo("""
                ["The debugger refused that condition." "count > 1"]""");
        assertThat(app.answerTo("""
                do-face in-dialog 'save-breakpoint
                receive-message [5 succeeded verified 2]
                none? workbench/dialog
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the AI activity links to service changes and shows only the selected file's read-only differences")
    void opensTheSessionChangesFromTheAiTab() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                press 'ai-tab
                receive-message [changed-files since 29-Dec-2026 []]
                empty? select first select face-of 'ai-changes 'faces 'faces
                """)).isEqualTo("#(true)");
        assertThat(app.answerTo("""
                receive-message [changed-files since 29-Dec-2026/9:15 [
                    [%main.reb modified added 1 removed 1]
                    [%notes.bin created]
                ]]
                press 'view-changes
                reduce [
                    workbench/page requests/1
                    get-facet first select face-of 'changed-paths 'faces 'contents
                    get-face face-of 'changes-since
                ]
                """)).contains("[code [1 get-changes %main.reb]", "main.reb", "+1", "-1", "notes.bin", "Since", "9:15");
        assertThat(app.answerTo("""
                receive-message [1 succeeded [[%main.reb [
                    [old-line 8 new-line 8 lines [unchanged "context" removed "old" added "new"]]
                ]]]]
                get-face face-of 'change-lines
                """)).contains("8", "context", "9", "- old", "+ new");
        assertThat(app.answerTo("""
                receive-message [changed-files since 30-Dec-2026 []]
                reduce [
                    workbench/page
                    same? workbench/parts/code-files first select face-of 'code-content 'faces
                    empty? select first select face-of 'ai-changes 'faces 'faces
                ]
                """)).isEqualTo("[code #(true) #(true)]");
    }

    @Test
    @DisplayName("the header's run destination sends the selected page port to the service")
    void runsInThePlaceChosenInTheHeader() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
                press 'run-place
                show-run-place-option 2
                pane: first select in-dialog 'run-options 'faces
                set-face select pane/names 'place-value "8080"
                keep-run-place
                press 'run
                reduce [get-facet face-of 'run-place 'text-body requests/1]
                """)).isEqualTo("""
                ["Page" [1 run-app place page port 8080]]""");
    }
}
