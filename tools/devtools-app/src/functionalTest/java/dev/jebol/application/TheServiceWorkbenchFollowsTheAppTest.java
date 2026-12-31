package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheServiceWorkbenchFollowsTheAppTest {

    private static final String OPEN_NOTES = """
            receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux]]
            """;

    private static final String HELPERS = """
            requests: copy []
            owner-link/lost?: false
            owner-link/send: func [request] [append/only requests request true]
            rows: func [name] [get-facet first select face-of name 'faces 'contents]
            text-of: func [row] [
                either block? row [rejoin collect [foreach [kind text] row [keep text]]] [row]
            ]
            texts: func [name] [collect [foreach row rows name [keep text-of row]]]
            shown: func [name] [collect [foreach face select face-of name 'faces [keep any [select face 'name '-]]]]
            offered: func [name] [get-facet face-of name 'texts]
            said: does [get-face face-of 'notice]
            state: does [reduce [get-face face-of 'status  get-facet face-of 'status 'tone]]
            filled: func [/local found walk] [
                found: copy []
                walk: func [panel] [
                    foreach face select panel 'faces [
                        if face/style = 'button [append found get-facet face 'text-body]
                        if select face 'faces [walk face]
                    ]
                ]
                walk top-panel
                found
            ]
            resize-window: func [size [pair!]] [
                workbench/window/size: size
                do-style workbench/window/data 'on-resize size
                fit-window
            ]
            true
            """;

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void startWorkbench() {
        app = TheDevtoolsApp.copiedInto(scratch);
        app.answerTo("system/options/data: %/data/");
        app.load("window.reb");
        app.answerTo("open-window/browser none none");
        assertThat(app.answerTo(HELPERS)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("Start shows the service's recent apps and the New form while no app is open")
    void startsWithTheRecentAppsAndNewForm() {
        assertThat(app.answerTo("""
                receive-message [recent-apps [[%/apps/notes/ "My notes"]]]
                reduce [
                    workbench/page
                    offered 'pages
                    shown 'tab-body
                    shown 'new-app-card
                    shown 'run-controls
                    texts 'recent
                ]
                """)).isEqualTo("""
                [start ["Start"] [start-page] [new-form] [] ["My notes   /apps/notes/"]]""");
    }

    @Test
    @DisplayName("an open app has four tabs, and choosing one shows its page and no other")
    void showsOnePageAtATime() {
        assertThat(app.answerTo(OPEN_NOTES + "offered 'pages")).isEqualTo("""
                ["Start" "Build with AI" "Code & debug" "Package"]""");
        assertThat(app.answerTo("""
                collect [
                    repeat number 4 [
                        set-face face-of 'pages number
                        do-face face-of 'pages
                        keep shown 'tab-body
                    ]
                ]
                """)).isEqualTo("[start-page ai-page code-page package-page]");
    }

    @Test
    @DisplayName("the Start form waits for the service, preserves a refused choice and offers both ways to work after creation")
    void submitsTheStartFormOnceAndOpensTheApp() {
        assertThat(app.answerTo("""
                press 'make-it
                reduce [empty? requests said]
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
                reduce [workbench/page get-face face-of 'new-place said]
                """)).isEqualTo("""
                [start "/apps/new-notes/" "That folder is already in use."]""");
        assertThat(app.answerTo("""
                press 'make-it
                receive-message [2 succeeded %/apps/new-notes/]
                receive-message [current-app %/apps/new-notes/ title "New notes" entry %main.reb platforms [linux]]
                receive-message [3 succeeded]
                reduce [workbench/page workbench/folder shown 'new-app-card get-face face-of 'created-title filled]
                """)).isEqualTo("""
                [start %/apps/new-notes/ [created] "New notes is ready" ["Build it with AI"]]""");
        assertThat(app.answerTo("press 'build-it  workbench/page")).isEqualTo("ai");
    }

    @Test
    @DisplayName("the workbench shows a shared run's output and asks the service to stop it")
    void showsTheRunOwnedByTheService() {
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [app-state running place window]
                receive-message [app-output-printed "Ready for notes^/"]
                press 'stop
                reduce [workbench/running? workbench/printed requests]
                """)).contains("#(true)", "Ready for notes", "[1 stop-app]").containsOnlyOnce("Ready for notes");
        assertThat(app.answerTo("""
                receive-message [app-state ended reason "Stopped"]
                reduce [workbench/running? state]
                """)).isEqualTo("[#(false) [\"Stopped\" idle]]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[idle] | [\"Not running\" idle]",
            "[starting place window] | [\"Starting\" good]",
            "[running place window] | [\"Running\" good]",
            "[awaiting-browser place browser] | [\"Open its page in a browser\" busy]",
            "[paused %main.reb 5 reason breakpoint] | [\"Paused at main.reb:5\" busy]",
            "[ended reason \"Done\"] | [\"Done\" idle]",
            "[failed reason \"begun^/** Script error: foo has no value^/** Near: foo^/\"] "
                    + "| [\"Failed: Script error: foo has no value\" bad]",
            "[failed reason \"The port is in use.^/\"] | [\"Failed: The port is in use.\" bad]",
            "[failed reason \"\"] | [\"Failed: the output says why\" bad]",
    })
    @DisplayName("the app's state is beside a dot of its own colour, and a failure says why")
    void saysTheState(String reported, String said) {
        assertThat(app.answerTo(OPEN_NOTES + "receive-message head insert " + reported + " 'app-state  state"))
                .isEqualTo(said);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "show-workbench-page 'start | [\"Create app\"]",
            "show-workbench-page 'ai | [\"Allow AI\"]",
            "receive-message [llm-permissions [run]] show-workbench-page 'ai | [\"Copy MCP settings\"]",
            "show-workbench-page 'code | [\"Run\"]",
            "show-workbench-page 'code receive-message [app-state running place window] | []",
            "receive-message [app-state paused %main.reb 5 reason breakpoint] | [\"Continue\"]",
            "show-workbench-page 'package | [\"Make packages\"]",
    })
    @DisplayName("each screen has its next step as its only filled button")
    void hasOneNextStep(String shown, String next) {
        assertThat(app.answerTo(OPEN_NOTES + "receive-message [app-state idle]  " + shown + "  filled")).isEqualTo(next);
    }

    @Test
    @DisplayName("Run is there while the app is not running, and Stop while it is")
    void offersOnlyWhatCanBeDone() {
        assertThat(app.answerTo(OPEN_NOTES + """
                show-workbench-page 'ai
                before: shown 'run-controls
                receive-message [app-state running place window]
                reduce [before shown 'run-controls]
                """)).isEqualTo("[[run-in run-place run] [run-in run-place stop]]");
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
        assertThat(app.answerTo(OPEN_NOTES + """
                before: shown 'ai-setup
                receive-message [llm-permissions [run test]]
                show-workbench-page 'ai
                receive-message [action-performed by "Claude Code" description "Ran the tests"]
                reduce [
                    before
                    shown 'ai-setup
                    is-chosen 'let-llm
                    is-chosen 'let-test
                    is-chosen 'let-code
                    shown 'abilities-card
                    texts 'llm-work
                ]
                """)).isEqualTo("""
                [[ai-off] [ai-on] #(true) #(true) #(false) [] ["Claude Code: Ran the tests"]]""");
        assertThat(app.answerTo("press 'show-abilities  shown 'abilities-card")).isEqualTo("[abilities]");
        assertThat(app.answerTo("press 'show-abilities  shown 'abilities-card")).isEqualTo("[]");
        assertThat(app.answerTo("""
                set-face face-of 'let-llm false
                press 'let-llm
                receive-message [app-state paused %main.reb 12 reason breakpoint]
                reduce [requests/1 workbench/page]
                """)).isEqualTo("[[1 block-llm] code]");
    }

    @Test
    @DisplayName("the MCP settings are JSON that starts the dev tools' jar, whatever is in its path")
    void writesTheMcpSettings() {
        assertThat(app.answerTo("""
                workbench/tools: to file! {/apps/my "JAR"/devtools.jar}
                settings-read: decode 'json make-mcp-settings
                reduce [settings-read/mcpServers/jebol/command settings-read/mcpServers/jebol/args]
                """)).isEqualTo("""
                ["java" ["-jar" {/apps/my "JAR"/devtools.jar} "mcp"]]""");
    }

    @Test
    @DisplayName("Package shows the app's platforms, current metadata checks and files made by the service")
    void showsThePackageCheckAndFilesForThisApp() {
        assertThat(app.answerTo("""
                receive-message [current-app %/apps/notes/ title "My notes" entry %main.reb platforms [linux web]]
                show-workbench-page 'package
                reduce [workbench/page is-chosen 'for-linux is-chosen 'for-web is-chosen 'for-mac requests]
                """)).isEqualTo("[package #(true) #(true) #(false) [[1 check-package]]]");
        assertThat(app.answerTo("""
                receive-message [1 failed reason "title is missing^/version is missing"]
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
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [script-files [%main.reb]]
                show-workbench-page 'code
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
                lines: rows 'source
                kind-of: func [row text] [
                    foreach [kind part] skip row 4 [if find/case part text [return kind]]
                    none
                ]
                line-text: func [row] [text-of skip row 4]
                reduce [
                    colouring-ran?
                    kind-of lines/2 "name"
                    kind-of lines/2 "{one; inside"
                    kind-of lines/3 "two}"
                    kind-of lines/3 "; a comment"
                    kind-of lines/4 {"a; b"}
                    kind-of lines/4 "42"
                    line-text lines/6
                    line-text lines/7
                ]
                """)).isEqualTo("""
                [#(false) definition string string comment string literal {"unfinished} "print 1"]""");
    }

    @Test
    @DisplayName("the source gutter shows distinct dots for pending, verified, and conditional breakpoints")
    void distinguishesBreakpointDotsAtTheirLines() {
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [script-files [%main.reb]]
                show-workbench-page 'code
                choose-file 1
                receive-message [1 succeeded text "Rebol []^/print 1^/print 2^/print 3"]
                receive-message [breakpoints [
                    [%main.reb 1 pending]
                    [%main.reb 2 verified]
                    [%main.reb 3 verified condition "true"]
                ]]
                collect [foreach row rows 'source [keep copy/part text-of row 1]]
                """)).isEqualTo("""
                ["○" "●" "◉" " "]""");
    }

    @Test
    @DisplayName("a shared pause selects the reported line and shows its controls and variables until the app goes on")
    void showsTheReportedLineOnlyWithCurrentPauseTools() {
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [script-files [%main.reb %lib/store.reb]]
                show-workbench-page 'ai
                receive-message [app-state running place window]
                reduce [shown 'run-tools shown 'code-content]
                """)).isEqualTo("[[pause again edit-breakpoint every-error] [file-rail editor]]");
        assertThat(app.answerTo("""
                receive-message [app-state paused %lib/store.reb 2 reason breakpoint]
                receive-message [1 succeeded text "Rebol []^/print {saved}"]
                reduce [
                    workbench/page workbench/file workbench/line
                    get-face face-of 'status
                    shown 'run-tools
                    shown 'code-content
                    requests
                ]
                """)).isEqualTo("""
                [code %lib/store.reb 2 "Paused at lib/store.reb:2" \
                [go over into out run-to again edit-breakpoint fold-paused] [file-rail editor paused-rail] \
                [[1 read-file %lib/store.reb] [2 list-calls]]]""");
        assertThat(app.answerTo("""
                receive-message [app-state running place window]
                receive-message [2 succeeded [[1 "save" %lib/store.reb 2]]]
                reduce [
                    workbench/page workbench/file
                    empty? workbench/calls
                    shown 'run-tools
                    shown 'code-content
                    length? requests
                ]
                """)).isEqualTo("""
                [code %lib/store.reb #(true) [pause again edit-breakpoint every-error] [file-rail editor] 2]""");
    }

    @Test
    @DisplayName("the files and the variables fold away as the window becomes narrow, come back as it widens, and stay as chosen between")
    void foldsThePartsAtTheSides() {
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [app-state paused %main.reb 2 reason breakpoint]
                resize-window 1100x760
                wide: shown 'code-content
                resize-window 640x700
                narrow: shown 'code-content
                press 'fold-paused
                resize-window 660x700
                chosen: shown 'code-content
                resize-window 1100x760
                reduce [wide narrow chosen shown 'code-content]
                """)).isEqualTo("""
                [[file-rail editor paused-rail] [editor] [editor paused-rail] [file-rail editor paused-rail]]""");
        assertThat(app.answerTo("""
                press 'fold-files
                reduce [shown 'code-content get-facet face-of 'fold-files 'text-body]
                """)).isEqualTo("""
                [[editor paused-rail] "Show files"]""");
    }

    @ParameterizedTest
    @CsvSource({"640, 700", "840, 700", "1100, 760", "1600, 1000"})
    @DisplayName("nothing on any page reaches past the side of the window")
    void fitsItsWidth(int wide, int high) {
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [llm-permissions [run]]
                receive-message [changed-files since 29-Dec-2026 [[%%main.reb modified added 1 removed 1]]]
                receive-message [app-state paused %%main.reb 2 reason breakpoint]
                workbench/files-folded?: workbench/paused-folded?: false
                press 'show-abilities
                set-face face-of 'run-place 4
                do-face face-of 'run-place
                past: copy []
                walk: func [gob across /local face] [
                    foreach sub any [gob/pane []] [
                        face: sub/data
                        if all [
                            object? face  select face 'name  same? sub select face 'gob
                            (across + sub/offset/x + sub/size/x) > %1$d
                        ] [append past face/name]
                        walk sub across + sub/offset/x
                    ]
                ]
                foreach page [start ai code package] [
                    show-workbench-page page
                    resize-window %1$dx%2$d
                    walk workbench/window 0
                ]
                past
                """.formatted(wide, high))).isEqualTo("[]");
    }

    @Test
    @DisplayName("debugger function keys send the same requests as their buttons only while the app is paused")
    void functionKeysDriveThePausedApp() {
        assertThat(app.answerTo(OPEN_NOTES + """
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
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [app-state paused %main.reb 2 reason error "Cannot divide by zero."]
                reduce [get-face face-of 'status said workbench/printed]
                """)).isEqualTo("""
                ["Paused at main.reb:2" "Cannot divide by zero." ["Cannot divide by zero." ""]]""");
    }

    @Test
    @DisplayName("the browser copies the selected service file's path even when an older source reply arrives last")
    void copiesTheLatestSelectedPath() {
        assertThat(app.answerTo(OPEN_NOTES + """
                receive-message [script-files [%main.reb %lib/store.reb]]
                show-workbench-page 'code
                choose-file 1
                choose-file 2
                receive-message [2 succeeded text "newer"]
                receive-message [1 succeeded text "older"]
                reduce [workbench/file workbench/source get-face face-of 'file-place]
                """)).isEqualTo("""
                [%lib/store.reb ["newer"] "lib/store.reb"]""");
        assertThat(app.answerTo("""
                copied: none
                copy-workbench-text: func [text] [copied: text]
                press 'hand-off-source
                reduce [copied length? requests get-facet face-of 'hand-off-source 'text-body]
                """)).isEqualTo("""
                ["/apps/notes/lib/store.reb" 2 "Copy file path"]""");
    }

    @Test
    @DisplayName("a breakpoint editor keeps its file and line when the selection changes and preserves a refused condition")
    void editsTheBreakpointAtTheLineItOpenedOn() {
        assertThat(app.answerTo(OPEN_NOTES + """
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
    @DisplayName("a long line of AI activity is broken between words, uses the list's width and is broken again when the window is resized")
    void wrapsTheAiActivityBetweenWords() {
        assertThat(app.answerTo(OPEN_NOTES + """
                show-workbench-page 'ai
                line: {Owner: The LLM's tools are on for: run, debug, code, use, test, package.}
                append line join " " line
                receive-message reduce ['action-performed 'by "Claude" 'description line]
                whole: join "Claude: " line
                joined: func [parts /local all-of-it] [
                    all-of-it: copy ""
                    foreach part parts [append all-of-it join " " part]
                    next all-of-it
                ]
                check-rows: does [
                    box: first select face-of 'llm-work 'faces
                    widest: 0
                    foreach part shown-parts: texts 'llm-work [widest: max widest text-width box part]
                    reduce [
                        whole = joined shown-parts
                        widest <= box/gob/size/x
                        widest > (box/gob/size/x / 2)
                    ]
                ]
                before: check-rows
                parts-when-wide: length? shown-parts
                workbench/window/size: 640x700
                do-style workbench/window/data 'on-resize 640x700
                fit-window
                reduce [before check-rows parts-when-wide > 1]
                """)).isEqualTo("[[#(true) #(true) #(true)] [#(true) #(true) #(true)] #(true)]");
    }

    private static final String SCROLLING = """
            scroll-to: func [name place [percent!] /local list] [
                list: face-of name
                set-face list/faces/2 place
                do-style list/faces/1 'on-scroll list/faces/2
            ]
            top-of: func [name /local list] [
                list: face-of name
                pick texts name 1 + to integer! round negate list/faces/1/gob/1/offset/y / list/faces/1/facets/row-size/y
            ]
            place-of: func [name /local list] [
                list: face-of name
                get-face list/faces/2
            ]
            act: func [number] [
                receive-message reduce ['action-performed 'by "Claude" 'description join "action " number]
            ]
            """;

    @Test
    @DisplayName("the AI activity stays where it is being read, and follows what is new only from its end")
    void keepsThePlaceInTheActivity() {
        assertThat(app.answerTo(OPEN_NOTES + SCROLLING + """
                show-workbench-page 'ai
                repeat number 200 [act number]
                at-end: place-of 'llm-work
                scroll-to 'llm-work 40%
                reading: top-of 'llm-work
                repeat number 5 [act 200 + number]
                still-reading: top-of 'llm-work
                scroll-to 'llm-work 100%
                act 206
                reduce [at-end reading = still-reading place-of 'llm-work last texts 'llm-work]
                """)).isEqualTo("""
                [100% #(true) 100% "Claude: action 206"]""");
    }

    @Test
    @DisplayName("the AI activity stays where it is being read when its oldest lines are dropped")
    void keepsThePlaceWhenOldActivityIsDropped() {
        assertThat(app.answerTo(OPEN_NOTES + SCROLLING + """
                show-workbench-page 'ai
                repeat number most-work [act number]
                scroll-to 'llm-work 40%
                reading: top-of 'llm-work
                repeat number 5 [act most-work + number]
                reduce [
                    reading = top-of 'llm-work
                    most-work = length? texts 'llm-work
                    first texts 'llm-work
                ]
                """)).isEqualTo("""
                [#(true) #(true) "Claude: action 6"]""");
    }

    @Test
    @DisplayName("one more action measures its own words alone, however much activity there is already")
    void measuresOnlyTheNewActivity() {
        assertThat(app.answerTo(OPEN_NOTES + SCROLLING + """
                show-workbench-page 'ai
                repeat number 100 [act number]
                measured: 0
                measure: :text-width
                text-width: func [face text] [measured: measured + 1 measure face text]
                act 101
                measured
                """)).isEqualTo("1");
    }

    @Test
    @DisplayName("the app's output stays where it is being read, and follows what is new only from its end")
    void keepsThePlaceInTheOutput() {
        assertThat(app.answerTo(OPEN_NOTES + SCROLLING + """
                show-workbench-page 'code
                receive-message [app-state running place window]
                repeat number 200 [receive-message reduce ['app-output-printed ajoin ["line " number newline]]]
                at-end: place-of 'output
                scroll-to 'output 40%
                reading: top-of 'output
                repeat number 5 [receive-message reduce ['app-output-printed ajoin ["more " number newline]]]
                reduce [at-end reading = top-of 'output]
                """)).isEqualTo("[100% #(true)]");
    }

    @Test
    @DisplayName("a save keeps the place in the changed files and in the change being read, which stays there until the new one comes")
    void keepsThePlaceInAChange() {
        assertThat(app.answerTo(OPEN_NOTES + SCROLLING + """
                changed: collect [repeat number 60 [
                    keep/only reduce [to file! ajoin ["file-" number ".reb"] 'modified 'added 1 'removed 1]
                ]]
                lines: collect [repeat number 300 [keep reduce ['added join "line " number]]]
                answer-change: does [
                    receive-message reduce [
                        first last requests 'succeeded
                        compose/deep/only [[%file-1.reb [[old-line 1 new-line 1 lines (lines)]]]]
                    ]
                ]
                receive-message reduce ['changed-files 'since 29-Dec-2026/9:15 changed]
                press 'view-changes
                answer-change
                scroll-to 'changed-paths 40%
                scroll-to 'change-lines 40%
                reading: reduce [top-of 'changed-paths top-of 'change-lines]
                receive-message reduce ['changed-files 'since 29-Dec-2026/9:15 changed]
                while-asking: reduce [top-of 'changed-paths top-of 'change-lines]
                answer-change
                reduce [
                    reading = while-asking
                    reading = reduce [top-of 'changed-paths top-of 'change-lines]
                    length? requests
                ]
                """)).isEqualTo("[#(true) #(true) 2]");
    }

    @Test
    @DisplayName("the value of evaluated code is shown when the code printed nothing")
    void showsAValueWithoutOutput() {
        assertThat(app.answerTo(OPEN_NOTES + """
                show-workbench-page 'code
                receive-message [app-state running place window]
                set-face face-of 'source-typed "6 * 7"
                press 'evaluate
                receive-message reduce [first last requests 'succeeded 'value "42" 'type 'integer! 'output ""]
                back back tail workbench/printed
                """)).isEqualTo("""
                ["== 42" ""]""");
    }

    @Test
    @DisplayName("the AI activity links to service changes and shows only the selected file's read-only differences")
    void opensTheSessionChangesFromTheAiTab() {
        assertThat(app.answerTo(OPEN_NOTES + """
                show-workbench-page 'ai
                receive-message [changed-files since 29-Dec-2026 []]
                reduce [shown 'activity-card offered 'code-view]
                """)).isEqualTo("""
                [[activity-title llm-work] ["Files"]]""");
        assertThat(app.answerTo("""
                receive-message [changed-files since 29-Dec-2026/9:15 [
                    [%main.reb modified added 1 removed 1]
                    [%notes.bin created]
                ]]
                press 'view-changes
                reduce [
                    workbench/page requests/1
                    texts 'changed-paths
                    offered 'code-view
                    shown 'editor
                    get-face face-of 'file-place
                ]
                """)).isEqualTo("""
                [code [1 get-changes %main.reb] ["main.reb  +1 -1" "notes.bin"] \
                ["Files" "Changes (2)"] [change-lines] "main.reb"]""");
        assertThat(app.answerTo("""
                receive-message [1 succeeded [[%main.reb [
                    [old-line 8 new-line 8 lines [unchanged "context" removed "old" added "new"]]
                ]]]]
                collect [foreach row texts 'change-lines [keep trim/lines replace/all row digit-wide-space #" "]]
                """)).isEqualTo("""
                ["Since 29-Dec-2026 9:15" "Line 8" "8 8 context" "9 - old" "9 + new"]""");
        assertThat(app.answerTo("""
                receive-message [changed-files since 30-Dec-2026 []]
                reduce [workbench/page shown 'editor shown 'activity-card]
                """)).isEqualTo("[code [source] [activity-title llm-work]]");
    }

    @Test
    @DisplayName("where to run is a drop-down in the header, and a page's port is sent to the service")
    void runsInThePlaceChosenInTheHeader() {
        assertThat(app.answerTo(OPEN_NOTES + """
                fields: collect [
                    repeat number 5 [
                        set-face face-of 'run-place number
                        do-face face-of 'run-place
                        keep/only exclude shown 'run-controls [run-in run-place run run-next]
                    ]
                ]
                reduce [select face-of 'run-place 'style  offered 'run-place  fields]
                """)).isEqualTo("""
                [drop-down ["Window" "Page" "Browser" "Android" "iOS simulator"] \
                [[] [run-port-label run-port] [run-port-label run-port] \
                [run-device-label run-device] [run-device-label run-device]]]""");
        assertThat(app.answerTo("""
                set-face face-of 'run-place 2
                do-face face-of 'run-place
                set-face face-of 'run-port "eighty"
                press 'run
                refused: said
                set-face face-of 'run-port "8080"
                press 'run
                reduce [refused said requests]
                """)).isEqualTo("""
                ["Enter a port number." "" [[1 run-app place page port 8080]]]""");
    }
}
