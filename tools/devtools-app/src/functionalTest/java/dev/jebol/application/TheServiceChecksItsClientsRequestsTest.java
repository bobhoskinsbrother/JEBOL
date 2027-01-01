package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheServiceChecksItsClientsRequestsTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void startService() throws IOException {
        Path notes = Files.createDirectories(scratch.resolve("apps/notes"));
        Files.writeString(notes.resolve("app.reb"), """
                title: "Notes"
                entry: %start.reb
                platforms: [mac web]
                """);
        Files.writeString(notes.resolve("start.reb"), "one");
        Files.writeString(Files.createDirectories(notes.resolve("build")).resolve("made.reb"), "ignored");
        Path other = Files.createDirectories(scratch.resolve("apps/other"));
        Files.writeString(other.resolve("app.reb"), "title: {Other}");
        Files.writeString(other.resolve("main.reb"), "two");
        Files.writeString(scratch.resolve("apps/info.txt"), "outside");
        app = TheDevtoolsApp.copiedInto(scratch).load("service.reb");
        app.answerTo("""
                owner-inbox: copy []
                llm-inbox: copy []
                request-names: make map! []
                record-message: func [inbox message] [
                    either integer? first message [
                        unless messages/is-answer select request-names message/1 message [cause-error 'user 'message "Invalid answer"]
                    ] [
                        unless messages/is-event message [cause-error 'user 'message "Invalid event"]
                    ]
                    append/only inbox message
                ]
                send-owner: func [message] [record-message owner-inbox message]
                send-llm: func [message] [record-message llm-inbox message]
                owner-client: service/connect "Window" 'all :send-owner
                llm-client: service/connect "Claude Code" [run debug] :send-llm
                submit: func [client request [block!]] [
                    put request-names request/1 either word? request/2 [request/2] ['unknown]
                    service/take-message client messages/write-message request
                ]
                notes: dirize clean-path %apps/notes/
                other: dirize clean-path %apps/other/
                open-notes: func [client] [submit client reduce [1 'open-app notes]]
                """);
    }

    @Test
    @DisplayName("only viewers of the selected app hear an LLM arrive, switch apps and disconnect once")
    void reportsWhereAnLlmWorks() {
        watchAnLlm();
        assertTrue("""
                submit owner-client reduce [2 'open-app notes]
                submit llm-client reduce [3 'open-app other]
                open-notes assistant
                open-notes assistant
                submit assistant reduce [4 'open-app other]
                service/disconnect assistant
                service/disconnect assistant
                all [
                    equal? changes-in owner-inbox [[llm-connected name "Helper"] [llm-disconnected name "Helper"]]
                    equal? changes-in llm-inbox [[llm-connected name "Helper"] [llm-disconnected name "Helper"]]
                    empty? changes-in helper-inbox
                ]
                """);
    }

    @Test
    @DisplayName("a late viewer sees the LLM already there and hears it leave on revocation but not on a refused switch")
    void reportsAnLlmLosingAccess() {
        watchAnLlm();
        assertTrue("""
                open-notes assistant
                open-notes owner-client
                write %apps/other/.jebol/ai.json {{"on":false}}
                submit assistant reduce [4 'open-app other]
                before: changes-in owner-inbox
                write %apps/notes/.jebol/ai.json {{"on":false}}
                service/watch-files
                service/disconnect assistant
                all [
                    equal? before [[llm-connected name "Helper"]]
                    equal? changes-in owner-inbox [[llm-connected name "Helper"] [llm-disconnected name "Helper"]]
                ]
                """);
    }

    @Test
    @DisplayName("what a debugger's old connection still reports after it was given up changes nothing")
    void ignoresAnOldConnection() throws IOException {
        try (ServerSocket debugger = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            app.answerTo(String.format("""
                    open-notes owner-client
                    debug: owner-client/current-app/debug
                    debug/connect %d
                    old: debug/connection
                    late: func [type] [
                        either error? outcome: try/all [
                            debug/hear make event! compose [type: (to lit-word! type) port: (old)] false
                        ] [outcome/id] ['nothing]
                    ]
                    outcome: none
                    debug/lose""", debugger.getLocalPort()));

            for (String type : List.of("lookup", "connect", "read", "wrote", "close", "error")) {
                assertThat(app.answerTo("late '" + type)).as(type).isEqualTo("nothing");
            }
            app.answerTo("debug/connect " + debugger.getLocalPort());
            app.answerTo("newer: debug/connection");
            for (String type : List.of("read", "wrote", "close", "error")) {
                assertThat(app.answerTo("late '" + type)).as(type).isEqualTo("nothing");
                assertTrue("same? newer debug/connection");
            }
            app.answerTo("debug/lose");
        }
    }

    private void watchAnLlm() {
        app.answerTo("""
                foreach folder [%apps/notes/.jebol/ %apps/other/.jebol/] [
                    make-dir/deep folder
                    write folder/ai.json {{"on":true,"allowed":["run"]}}
                ]
                helper-inbox: copy []
                assistant: service/connect/llm "Helper" [] func [message] [record-message helper-inbox message]
                changes-in: func [inbox] [
                    collect [
                        foreach message inbox [
                            if find [llm-connected llm-disconnected] message/1 [keep/only message]
                        ]
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("a client receives the protocol version, its permissions and its initial app state")
    void aClientReceivesItsInitialState() {
        assertTrue("""
                all [
                    parse owner-inbox [
                        into ['service-version 'release string! 'messages integer!]
                        into ['permissions 'all]
                        into ['recent-apps into [end]]
                        into ['current-app 'none]
                    ]
                    owner-inbox/1/5 = messages/version
                    equal? llm-inbox/1 owner-inbox/1
                    equal? llm-inbox/2 [permissions [run debug]]
                    equal? llm-inbox/3 owner-inbox/3
                    equal? llm-inbox/4 [current-app none]
                ]
                """);
    }

    @Test
    @DisplayName("unreadable or unnumbered messages are rejected without being evaluated")
    void unreadableMessagesAreRejected() {
        assertTrue("""
                was-done: no
                clear owner-inbox
                service/take-message owner-client {[1 stop-service] was-done: yes}
                service/take-message owner-client {[stop-service]}
                all [
                    not was-done
                    parse owner-inbox [2 into ['message-rejected 'reason string!]]
                ]
                """);
    }

    @Test
    @DisplayName("unknown requests and bad arguments fail under their own request numbers")
    void badRequestsFailUnderTheirOwnNumbers() {
        assertTrue("""
                was-done: no
                clear owner-inbox
                submit owner-client [71 fly]
                submit owner-client [72 stop-service (was-done: yes)]
                submit owner-client [73]
                all [
                    not was-done
                    3 = length? owner-inbox
                    equal? owner-inbox/1 [71 failed reason {there is no request fly}]
                    equal? owner-inbox/2 [72 failed reason {stop-service does not take these arguments}]
                    owner-inbox/3/1 = 73
                    owner-inbox/3/2 = 'failed
                ]
                """);
    }

    @Test
    @DisplayName("a restricted client cannot stop the service or request an ability it lacks")
    void restrictedClientsCannotUseOtherAbilities() {
        assertTrue("""
                clear llm-inbox
                submit llm-client [81 stop-service]
                submit llm-client [82 evaluate-code {1 + 1}]
                all [
                    4 = length? owner-inbox
                    equal? llm-inbox [
                        [81 failed reason {stop-service requires owner permission}]
                        [82 failed reason {evaluate-code requires code permission}]
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("a brief reconnection starts a fresh hour, and the unused service stops at its boundary")
    void stopsAfterAnUninterruptedHour() {
        assertTrue("""
                service/disconnect owner-client
                service/disconnect llm-client
                start: 27-Dec-2026/10:00:00
                service/check-idle start
                service/check-idle start + 0:59:59
                viewer: service/connect "Viewer" [run] :send-owner
                service/disconnect viewer
                service/check-idle start + 1:00:00
                service/check-idle start + 1:59:59
                running: not service/stopped?
                service/check-idle start + 2:00:00
                all [running service/stopped? error? try [service/connect "Too late" 'all :send-owner]]
                """);
    }

    @Test
    @DisplayName("neither a connected viewer nor a running app counts towards the idle hour")
    void keepsServingARunWithoutViewers() {
        recordCommands();
        assertTrue("""
                start: 27-Dec-2026/10:00:00
                service/check-idle start
                service/check-idle start + 2:00:00
                submit owner-client [10 run-app]
                service/disconnect owner-client
                service/disconnect llm-client
                service/check-idle start + 2:00:00
                service/check-idle start + 4:00:00
                active: 1 = length? commands/active
                commands/stop-all
                service/check-idle start + 4:00:00
                service/check-idle start + 4:59:59
                running: not service/stopped?
                service/check-idle start + 5:00:00
                all [active running service/stopped?]
                """);
    }

    @Test
    @DisplayName("a disconnected client cannot stop the service and receives no further events")
    void disconnectedClientsCannotSendOrReceive() {
        assertTrue("""
                clear owner-inbox
                clear llm-inbox
                service/disconnect owner-client
                submit owner-client [84 stop-service]
                remained-running: not service/stopped?
                other-owner: service/connect "Terminal" 'all :send-owner
                submit other-owner [85 stop-service]
                all [
                    remained-running
                    6 = length? owner-inbox
                    parse llm-inbox [into ['service-stopped 'reason string!]]
                ]
                """);
    }

    @Test
    @DisplayName("the owner receives success before service-stopped, the last message for every client")
    void anOwnerCanStopTheService() {
        assertTrue("""
                clear owner-inbox
                clear llm-inbox
                submit owner-client [91 stop-service]
                submit owner-client [92 stop-service]
                service/take-message llm-client {invalid}
                all [
                    equal? owner-inbox [
                        [91 succeeded]
                        [service-stopped reason {stop-service was requested}]
                    ]
                    equal? llm-inbox reduce [owner-inbox/2]
                ]
                """);
    }

    @Test
    @DisplayName("a directory lists its immediate files and identifies app folders by title")
    void listsDirectory() {
        assertTrue("""
                submit owner-client reduce [7 'list-dir dirize clean-path %apps/]
                equal? last owner-inbox [7 succeeded [[%info.txt] [%notes/ app "Notes"] [%other/ app "Other"]]]
                """);
    }

    @Test
    @DisplayName("opening reports the declaration and scripts before success, leaving build output out")
    void opensAnApp() {
        assertTrue("""
                clear owner-inbox
                open-notes owner-client
                all [
                    find/only owner-inbox reduce ['current-app notes 'title "Notes" 'entry %start.reb 'platforms [mac web]]
                    find/only owner-inbox [script-files [%app.reb %start.reb]]
                    equal? last owner-inbox [1 succeeded]
                    equal? last llm-inbox reduce ['recent-apps reduce [reduce [notes "Notes"]]]
                ]
                """);
    }

    @Test
    @DisplayName("an unsuccessful open keeps the selection and leaving one app preserves another client's app")
    void independentSelections() {
        assertTrue("""
                open-notes owner-client
                submit llm-client reduce [2 'open-app other]
                clear owner-inbox
                clear llm-inbox
                submit owner-client reduce [3 'open-app clean-path %apps/]
                submit owner-client [4 read-file %start.reb]
                submit owner-client [5 leave-app]
                submit owner-client [6 read-file %start.reb]
                submit llm-client [7 read-file %main.reb]
                all [
                    owner-inbox/1/2 = 'failed
                    equal? owner-inbox/2 [4 succeeded text "one"]
                    equal? owner-inbox/3 [current-app none]
                    equal? owner-inbox/4 [5 succeeded]
                    owner-inbox/5/2 = 'failed
                    equal? llm-inbox [[7 succeeded text "two"]]
                ]
                """);
    }

    @Test
    @DisplayName("forgetting removes an app from everyone's recent list and leaves its files open")
    void forgetsOnlyHistory() {
        assertTrue("""
                open-notes llm-client
                clear llm-inbox
                submit owner-client reduce [8 'forget-app notes]
                submit llm-client [9 read-file %start.reb]
                all [
                    equal? last owner-inbox [8 succeeded]
                    equal? llm-inbox [[recent-apps []] [9 succeeded text "one"]]
                ]
                """);
    }

    @Test
    @DisplayName("the service refuses absolute paths and parent traversal even when they lead back inside")
    void refusesPathsOutsideTheApp() {
        assertTrue("""
                open-notes llm-client
                clear llm-inbox
                submit llm-client [10 read-file %../info.txt]
                submit llm-client reduce [11 'read-file notes/start.reb]
                submit llm-client [12 read-file %../notes/start.reb]
                submit llm-client [13 read-file %start.reb]
                all [
                    4 = length? llm-inbox
                    parse llm-inbox [3 into [integer! 'failed 'reason string!] skip]
                    equal? last llm-inbox [13 succeeded text "one"]
                ]
                """);
    }

    @Test
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC},
            because = "creating symbolic links on Windows needs privileges the test user may lack")
    @DisplayName("a linked file and a linked folder cannot expose files outside the app")
    void refusesEscapingLinks() throws IOException {
        Path notes = scratch.resolve("apps/notes");
        Files.createSymbolicLink(notes.resolve("link.reb"), Path.of("../other/main.reb"));
        Files.createSymbolicLink(notes.resolve("lib"), Path.of("../other"));
        assertTrue("""
                clear llm-inbox
                open-notes llm-client
                submit llm-client [2 read-file %link.reb]
                submit llm-client [3 read-file %lib/main.reb]
                all [
                    find/only llm-inbox [script-files [%app.reb %start.reb]]
                    parse skip tail llm-inbox -3 [into [integer! 'succeeded] 2 into [integer! 'failed 'reason string!]]
                ]
                """);
    }

    @Test
    @DisplayName("a save reaches both viewers once and stops reaching a client that switches apps")
    void reportsSaves() throws IOException {
        app.answerTo("""
                open-notes owner-client
                open-notes llm-client
                clear owner-inbox
                clear llm-inbox
                """);
        Files.writeString(scratch.resolve("apps/notes/start.reb"), "changed");
        assertTrue("""
                service/watch-files
                service/watch-files
                all [
                    equal? owner-inbox [[file-saved %start.reb]]
                    equal? llm-inbox owner-inbox
                ]
                """);
        app.answerTo("""
                submit llm-client reduce [2 'open-app other]
                clear owner-inbox
                clear llm-inbox
                """);
        Files.writeString(scratch.resolve("apps/notes/new.r3"), "changed");
        assertTrue("""
                service/watch-files
                all [
                    empty? llm-inbox
                    find/only owner-inbox [script-files [%app.reb %new.r3 %start.reb]]
                    find/only owner-inbox [file-saved %new.r3]
                    true
                ]
                """);
    }

    @Test
    @DisplayName("a declaration change reaches current viewers and clients opening the same app later")
    void refreshesTheDeclaration() throws IOException {
        app.answerTo("""
                open-notes owner-client
                clear owner-inbox
                """);
        Files.writeString(scratch.resolve("apps/notes/app.reb"), """
                title: "Next"
                entry: %next.reb
                platforms: [linux]
                """);
        assertTrue("""
                expected: reduce ['current-app notes 'title "Next" 'entry %next.reb 'platforms [linux]]
                service/watch-files
                updated: copy owner-inbox
                open-notes llm-client
                all [
                    find/only updated expected
                    find/only llm-inbox expected
                    true
                ]
                """);
    }

    @Test
    @DisplayName("set-java remembers a JDK and rejects a replacement without jpackage")
    void setsJava() throws IOException {
        Path home = Files.createDirectories(scratch.resolve("jdk"));
        Files.writeString(home.resolve("release"), """
                JAVA_VERSION="25.0.1"
                """);
        Path bin = Files.createDirectories(home.resolve("bin"));
        Files.createFile(bin.resolve("jpackage"));
        Files.createFile(bin.resolve("jpackage.exe"));
        assertTrue("""
                clear owner-inbox
                submit owner-client reduce [14 'set-java clean-path %jdk/]
                submit owner-client reduce [15 'set-java notes]
                all [
                    equal? owner-inbox/1 [14 succeeded]
                    owner-inbox/2/2 = 'failed
                    equal? settings/java clean-path %jdk/
                ]
                """);
    }

    @Test
    @DisplayName("a run needs an open app and release packaging requires the owner even before launch")
    void checksTheTargetAndPermissionBeforeLaunching() {
        assertTrue("""
                submit owner-client [60 run-app]
                submit llm-client [61 package-release]
                all [
                    equal? last owner-inbox [60 failed reason "Open an app first."]
                    equal? last llm-inbox [61 failed reason "package-release requires owner permission"]
                ]
                """);
    }

    @Test
    @DisplayName("the destination can deny an LLM before any files arrive, and changing access takes effect on the next request")
    void checksTheAppsPermissions() {
        assertTrue("""
                make-dir/deep %apps/other/.jebol/
                write %apps/other/.jebol/ai.json {{"on":false,"allowed":["run"]}}
                open-notes owner-client
                open-notes llm-client
                clear llm-inbox
                submit llm-client reduce [2 'open-app other]
                refused: parse llm-inbox [into [integer! 'failed 'reason string!]]
                make-dir/deep %apps/notes/.jebol/
                write %apps/notes/.jebol/ai.json {{"on":true,"allowed":["run","code"]}}
                submit llm-client [3 set-breakpoint %start.reb 1]
                submit llm-client [4 evaluate-code "1 + 1"]
                submit llm-client [5 read-file %start.reb]
                checked: all [
                    find/only llm-inbox [3 failed reason "set-breakpoint requires debug permission"]
                    find/only llm-inbox [4 failed reason "evaluate-code requires code permission"]
                    equal? last llm-inbox [5 succeeded text "one"]
                ]
                write %apps/notes/.jebol/ai.json "broken"
                submit llm-client [6 read-file %start.reb]
                blocked: 'failed = second last llm-inbox
                service/watch-files
                clear llm-inbox
                submit owner-client [7 set-breakpoint %start.reb 1]
                all [
                    refused checked blocked
                    empty? llm-inbox
                    find/only owner-inbox [llm-permissions blocked]
                    equal? last owner-inbox [7 succeeded pending 1]
                ]
                """);
    }

    @Test
    @DisplayName("the owner reopening an app cannot hide a revocation from its existing viewers")
    void checksExistingViewersOnReopen() {
        recordCommands();
        assertTrue("""
                make-dir/deep %apps/notes/.jebol/
                write %apps/notes/.jebol/ai.json {{"on":false,"allowed":[]}}
                open-notes owner-client
                submit owner-client [10 run-app]
                all [
                    find/only llm-inbox [current-app none]
                    not find mold llm-inbox "app-output-printed"
                    none? llm-client/current-app
                ]
                """);
    }

    @Test
    @DisplayName("a block takes effect before the next poll and withholds output from an outstanding status request")
    void revokesOutstandingAccess() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                commands/poll
                clear llm-inbox
                submit llm-client [11 get-app-status until-output "secret"]
                make-dir/deep %apps/notes/.jebol/
                write %apps/notes/.jebol/ai.json {{"on":false,"allowed":["run"]}}
                commands/output first commands/active "secret"
                commands/poll
                service/watch-files
                all [
                    not find mold llm-inbox "secret"
                    find/only llm-inbox [current-app none]
                    find/only llm-inbox [11 failed reason "get-app-status requires run permission"]
                    find/only owner-inbox [app-output-printed "secret"]
                    true
                ]
                """);
    }

    @Test
    @DisplayName("a denied open never starts watching that app, even if its files change")
    void refusesBeforeWatching() {
        assertTrue("""
                make-dir/deep %apps/other/.jebol/
                write %apps/other/.jebol/ai.json {{"on":false,"allowed":[]}}
                submit llm-client reduce [2 'open-app other]
                write %apps/other/main.reb "new contents"
                service/watch-files
                all [
                    'failed = second last llm-inbox
                    empty? app-files/opened
                    empty? settings/folders
                ]
                """);
    }

    @Test
    @DisplayName("only the owner can save permissions, and a pending choice keeps its original app")
    void savesTheOwnersChoice() {
        recordCommands();
        assertTrue("""
                choices: copy []
                commands/launch: func [job words] [
                    append/only choices words
                    ai-command/process: 1
                    ai-command/ended: none
                ]
                submit llm-client [10 allow-llm [code]]
                submit llm-client [11 block-llm]
                denied: parse llm-inbox [2 into [integer! 'failed 'reason string!]]
                submit owner-client [12 allow-llm [run]]
                waiting: empty? owner-inbox
                submit owner-client reduce [13 'open-app other]
                clear owner-inbox
                make-dir/deep %apps/notes/.jebol/
                write %apps/notes/.jebol/ai.json {{"on":true,"allowed":["run"]}}
                ai-command/look: does [ai-command/ended: 0 ai-command/process: none copy ""]
                commands/poll
                submit llm-client [14 set-breakpoint %start.reb 1]
                result: last llm-inbox
                all [
                    denied waiting
                    equal? choices reduce [reduce ["ai" "--on" "--only=run" to-local-file notes]]
                    equal? owner-inbox [[12 succeeded]]
                    find/only llm-inbox [llm-permissions [run]]
                    equal? result [14 failed reason "set-breakpoint requires debug permission"]
                ]
                """);
    }

    @Test
    @DisplayName("a failed permission change reports the command's error without granting anything")
    void reportsPermissionFailures() {
        recordCommands();
        assertTrue("""
                commands/launch: func [job words] [ai-command/process: 1]
                ai-command/look: does [ai-command/ended: 1 ai-command/process: none "Cannot save"]
                submit owner-client [12 block-llm]
                commands/poll
                commands/poll
                all [
                    equal? owner-inbox [[12 failed reason "Cannot save"]]
                    empty? llm-inbox
                ]
                """);
    }

    @Test
    @DisplayName("only the owner can choose the editor and open a file with its line as a single argument")
    void opensTheOwnersEditor() throws IOException {
        Files.writeString(scratch.resolve("apps/notes/a file.reb"), "one");
        assertTrue("""
                open-notes owner-client
                open-notes llm-client
                clear owner-inbox
                clear llm-inbox
                launches: copy []
                call: func [words] [append/only launches words 123]
                submit owner-client [10 open-in-editor %start.reb]
                submit owner-client [11 set-editor {"My Editor" -g}]
                submit llm-client [12 set-editor "another"]
                submit llm-client [13 open-in-editor %start.reb]
                submit owner-client [14 open-in-editor %a%20file.reb 3]
                submit owner-client [15 open-in-editor %start.reb]
                kept: make map! load/all settings-file
                all [
                    owner-inbox/1/2 = 'failed
                    equal? owner-inbox/2 [11 succeeded]
                    parse llm-inbox [2 into [integer! 'failed 'reason string!]]
                    equal? owner-inbox/3 [14 succeeded]
                    equal? owner-inbox/4 [15 succeeded]
                    equal? kept/editor {"My Editor" -g}
                    equal? launches reduce [
                        reduce ["My Editor" "-g" join to-local-file join notes %a%20file.reb ":3"]
                        reduce ["My Editor" "-g" to-local-file join notes %start.reb]
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("invalid editor choices and paths launch nothing, and a launch error leaves the choice intact")
    void checksTheEditorsArguments() {
        assertTrue("""
                open-notes owner-client
                submit owner-client [1 set-editor "code -g"]
                clear owner-inbox
                launches: copy []
                call: func [words] [append/only launches words cause-error 'user 'message "Editor missing"]
                submit owner-client [2 set-editor "  "]
                submit owner-client [3 set-editor {"unfinished}]
                submit owner-client [4 open-in-editor %../other/main.reb]
                submit owner-client [5 open-in-editor %start.reb 0]
                submit owner-client [6 open-in-editor %missing.reb]
                submit owner-client [7 open-in-editor %build/]
                submit owner-client [8 open-in-editor %start.reb 1]
                all [
                    parse owner-inbox [7 into [integer! 'failed 'reason string!]]
                    1 = length? launches
                    equal? copy/part launches/1 2 ["code" "-g"]
                ]
                """);
    }

    @Test
    @DisplayName("a second viewer replaces a pending breakpoint and every viewer receives the same options")
    void sharesBreakpoints() {
        assertTrue("""
                open-notes owner-client
                open-notes llm-client
                clear owner-inbox
                clear llm-inbox
                submit owner-client [90 set-breakpoint %start.reb 3 condition "x > 1"]
                submit llm-client [91 set-breakpoint %start.reb 3 message "x is {x}"]
                all [
                    equal? owner-inbox [
                        [breakpoints [[%start.reb 3 pending condition "x > 1"]]]
                        [90 succeeded pending 3]
                        [breakpoints [[%start.reb 3 pending message "x is {x}"]]]
                    ]
                    equal? llm-inbox/1 owner-inbox/1
                    equal? llm-inbox/2 owner-inbox/3
                    equal? last llm-inbox [91 succeeded pending 3]
                ]
                """);
    }

    @Test
    @DisplayName("clearing a line, a file or all breakpoints never clears another app's")
    void clearsOnlySelectedBreakpoints() {
        assertTrue("""
                open-notes owner-client
                submit llm-client reduce [2 'open-app other]
                submit llm-client [3 set-breakpoint %main.reb 1]
                submit owner-client [4 set-breakpoint %start.reb 1]
                submit owner-client [5 set-breakpoint %start.reb 2]
                submit owner-client [6 set-breakpoint %app.reb 1]
                clear owner-inbox
                clear llm-inbox
                submit owner-client [7 clear-breakpoints %start.reb 2]
                submit owner-client [8 clear-breakpoints %start.reb]
                submit owner-client [9 clear-breakpoints]
                isolated: empty? llm-inbox
                submit owner-client reduce [10 'open-app other]
                all [
                    isolated
                    equal? owner-inbox/1 [breakpoints [[%start.reb 1 pending] [%app.reb 1 pending]]]
                    equal? owner-inbox/3 [breakpoints [[%app.reb 1 pending]]]
                    equal? owner-inbox/5 [breakpoints []]
                    find/only owner-inbox [breakpoints [[%main.reb 1 pending]]]
                    true
                ]
                """);
    }

    @Test
    @DisplayName("bad lines and paths fail without altering breakpoints, and error filters are per app")
    void validatesDebugRequests() {
        assertTrue("""
                open-notes owner-client
                submit llm-client reduce [2 'open-app other]
                clear owner-inbox
                submit owner-client [3 set-breakpoint %start.reb 0]
                submit owner-client [4 set-breakpoint %../other/main.reb 1]
                submit owner-client [5 pause-on-errors every]
                submit llm-client [6 pause-on-errors none]
                all [
                    parse owner-inbox [2 into [integer! 'failed 'reason string!] into [integer! 'succeeded]]
                    equal? last llm-inbox [6 succeeded]
                    owner-client/current-app/debug/error-filter = 'every
                    llm-client/current-app/debug/error-filter = 'none
                ]
                """);
    }

    @Test
    @DisplayName("the service attaches to the run once even when the port announcement arrives in pieces")
    void connectsToTheRun() {
        recordCommands();
        assertTrue("""
                ports: copy []
                owner-client/current-app/debug/connect: func [number] [append ports number]
                submit owner-client [10 run-app]
                job: first commands/active
                commands/output job "Debugging at 127.0.0.1:12"
                commands/output job "345^/"
                commands/output job "more^/"
                equal? ports [12345]
                """);
    }

    @Test
    @DisplayName("only the requester gets the answer, and both viewers see the line the debugger chose")
    void reportsVerifiedLine() {
        recordCommands();
        assertTrue("""
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                submit llm-client [10 set-breakpoint %start.reb 1]
                unanswered: true
                foreach item llm-inbox [if integer? item/1 [unanswered: false]]
                clear owner-inbox
                clear llm-inbox
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"breakpoints":[{"verified":true,"id":5,"line":2}]}}
                }
                all [
                    unanswered
                    equal? owner-inbox [[breakpoints [[%start.reb 2 verified]]]]
                    equal? llm-inbox [[breakpoints [[%start.reb 2 verified]]] [10 succeeded verified 2]]
                ]
                """);
    }

    @Test
    @DisplayName("a refusal and a lost debugger each fail their outstanding request once")
    void endsUnansweredRequests() {
        recordCommands();
        assertTrue("""
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                submit owner-client [10 set-breakpoint %start.reb 1]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":false,"message":"No such source"}
                }
                submit owner-client [11 set-breakpoint %start.reb 2]
                adapter/lose
                adapter/lose
                answers: collect [foreach item owner-inbox [if integer? item/1 [keep/only item]]]
                all [
                    2 = length? answers
                    equal? answers/1 [10 failed reason "No such source"]
                    equal? copy/part answers/2 3 [11 failed reason]
                    string? answers/2/4
                ]
                """);
    }

    @Test
    @DisplayName("a status request needs an app and a nonnegative timeout, and an idle app answers immediately")
    void checksStatusRequests() {
        assertTrue("""
                clear owner-inbox
                submit owner-client [10 get-app-status]
                refused: owner-inbox/1/2 = 'failed
                open-notes owner-client
                clear owner-inbox
                submit owner-client [11 get-app-status timeout -1]
                submit owner-client [12 get-app-status]
                all [
                    refused
                    owner-inbox/1/2 = 'failed
                    equal? owner-inbox/2 [12 succeeded app-state [idle] output "" load-problems []]
                ]
                """);
    }

    @Test
    @DisplayName("run and status answers consume only their own client's unread output, even across app switches")
    void keepsOutputForEachViewer() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app until-output "ready"]
                job: first commands/active
                commands/output job "ready"
                commands/poll
                submit owner-client reduce [11 'open-app other]
                open-notes owner-client
                clear owner-inbox
                clear llm-inbox
                submit owner-client [12 get-app-status until-output "ready"]
                submit llm-client [13 get-app-status until-output "ready"]
                commands/poll
                waiting: empty? owner-inbox
                commands/output job "ready again"
                commands/poll
                submit owner-client [14 get-app-status timeout 0]
                commands/poll
                all [
                    waiting
                    equal? llm-inbox/1 [13 succeeded app-state [running place window] output "ready" load-problems []]
                    equal? owner-inbox/2 [12 succeeded app-state [running place window] output "ready again" load-problems []]
                    equal? last owner-inbox [14 succeeded app-state [running place window] output "" load-problems []]
                    1 = length? commands/active
                ]
                """);
    }

    @Test
    @DisplayName("a restart ends every outstanding wait once and starts a fresh output history")
    void answersBeforeRestarting() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                submit llm-client [11 get-app-status]
                commands/output first commands/active "before"
                submit owner-client [12 restart-app timeout 0]
                commands/output first commands/active "after"
                commands/poll
                commands/poll
                answers: collect [foreach item llm-inbox [if integer? item/1 [keep/only item]]]
                all [
                    equal? answers [[11 succeeded app-state [ended reason "Restarted"] output "before" load-problems []]]
                    equal? last owner-inbox [12 succeeded app-state [running place window] output "after" load-problems []]
                ]
                """);
    }

    @Test
    @DisplayName("status checks saved files with the debugger and reports load problems as soon as the app wants input")
    void checksSavedFilesBeforeAnswering() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                write %apps/notes/start.reb "changed source"
                service/watch-files
                clear llm-inbox
                submit llm-client [11 get-app-status]
                adapter/hear-event "runWaits" make map! []
                commands/poll
                unanswered: true
                foreach item llm-inbox [if integer? item/1 [unanswered: false]]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"run":1,"hasBegun":true,"isOpen":true,"problems":["Missing script"]}}
                }
                commands/poll
                result: last llm-inbox
                all [
                    unanswered
                    find to string! first adapter/leaving "checkFiles"
                    equal? copy/part result 9 [
                        11 succeeded app-state [running place window] output ""
                        load-problems [["Missing script"]] seconds-since-save
                    ]
                    integer? result/10
                    result/10 >= 0
                ]
                """);
    }

    @Test
    @DisplayName("running to a logpoint makes it stop privately and restores its message at the next pause anywhere")
    void restoresTheLogpoint() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                submit owner-client [11 set-breakpoint %start.reb 4 message "hello"]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/is-stopped: true
                clear llm-inbox
                submit llm-client [12 run-to-line %start.reb 4]
                hidden: all [empty? llm-inbox 1 = length? adapter/leaving]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"breakpoints":[{"verified":true,"id":2,"line":4}]}}
                }
                adapter/receive decode 'json {
                    {"type":"response","request_seq":2,"success":true,"body":{}}
                }
                adapter/hear-event "stopped" make map! [reason "exception" text "Earlier error"]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":4,"success":true,"body":{"stackFrames":[]}}
                }
                commands/poll
                all [
                    hidden
                    not find to string! adapter/leaving/1 "hello"
                    find to string! adapter/leaving/2 "continue"
                    find to string! adapter/leaving/3 "hello"
                    equal? adapter/list-breakpoints [breakpoints [[%start.reb 4 pending message "hello"]]]
                    equal? last llm-inbox [
                        12 succeeded app-state [paused reason error "Earlier error"] output "" load-problems []
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("a refusal to continue removes the private breakpoint before the next request")
    void restoresAfterRefusal() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/is-stopped: true
                submit llm-client [11 run-to-line %start.reb 4]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"breakpoints":[{"verified":true,"id":2,"line":4}]}}
                }
                adapter/receive decode 'json {
                    {"type":"response","request_seq":2,"success":false,"message":"Cannot continue"}
                }
                submit owner-client [12 step-over]
                all [
                    equal? last llm-inbox [11 failed reason "Cannot continue"]
                    4 = length? adapter/leaving
                    find to string! adapter/leaving/3 "setBreakpoints"
                    find to string! adapter/leaving/4 "next"
                    true
                ]
                """);
    }

    @Test
    @DisplayName("invalid and unverified destinations never resume or leave a temporary breakpoint behind")
    void refusesAnUnreachableLine() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/is-stopped: true
                clear llm-inbox
                submit llm-client [11 run-to-line %../other/main.reb 1]
                submit llm-client [12 run-to-line %start.reb 0]
                submit llm-client [13 run-to-line %start.reb 99]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"breakpoints":[{"verified":false,"id":2}]}}
                }
                all [
                    parse llm-inbox [3 into [integer! 'failed 'reason string!]]
                    2 = length? adapter/leaving
                    find to string! adapter/leaving/1 "99"
                    find to string! adapter/leaving/2 "setBreakpoints"
                    not find to string! adapter/leaving/2 "99"
                    equal? adapter/list-breakpoints [breakpoints []]
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("a pause and a step answer with the new stop, then resume waits for the requested output")
    void controlsTheRun() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                commands/poll
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                accept: func [number body] [
                    adapter/receive make map! reduce [
                        'type "response" 'request_seq number 'success true 'body body
                    ]
                ]
                stop-at: func [reason number] [
                    adapter/hear-event "stopped" make map! reduce ['reason reason]
                    accept number make map! [stackFrames []]
                    commands/poll
                ]
                clear llm-inbox
                submit llm-client [11 pause]
                accept 1 make map! []
                stop-at "pause" 2
                submit llm-client [12 step-over]
                commands/poll
                accept 3 make map! []
                commands/poll
                stop-at "step" 4
                submit llm-client [13 resume until-output "ok"]
                accept 5 make map! []
                commands/output first commands/active "ok"
                commands/poll
                answers: collect [foreach item llm-inbox [if integer? item/1 [keep/only item]]]
                all [
                    equal? answers [
                        [11 succeeded app-state [paused reason request] output "" load-problems []]
                        [12 succeeded app-state [paused reason step] output "" load-problems []]
                        [13 succeeded app-state [running place window] output "ok" load-problems []]
                    ]
                    find to string! adapter/leaving/1 "pause"
                    find to string! adapter/leaving/3 "next"
                    find to string! adapter/leaving/5 "continue"
                    true
                ]
                """);
    }

    @Test
    @DisplayName("invalid moves send nothing and a refused step preserves the stop for another client")
    void refusesInvalidMoves() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                clear llm-inbox
                submit llm-client [11 pause]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                submit llm-client [12 step-out]
                adapter/is-stopped: true
                submit llm-client [13 pause]
                submit llm-client [14 step-into timeout -1]
                submit llm-client [15 step-into]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":false,"message":"Cannot enter"}
                }
                submit owner-client [16 step-out]
                all [
                    parse llm-inbox [5 into [integer! 'failed 'reason string!]]
                    equal? last llm-inbox [15 failed reason "Cannot enter"]
                    2 = length? adapter/leaving
                    find to string! adapter/leaving/1 "stepIn"
                    find to string! adapter/leaving/2 "stepOut"
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("a paused app answers through the debugger with all its windows, including text longer than one reply")
    void listsWindows() {
        pauseWithVariables();
        assertTrue("""
                long-title: head insert/dup copy "" "x" 5100
                system/view/screen-gob: make gob! []
                pane: make gob! [size: 400x300]
                pane/text: long-title
                append system/view/screen-gob pane
                submit owner-client [10 list-windows]
                count: 0
                while [all [count < 10 not empty? adapter/leaving]] [
                    count: count + 1
                    packet: decode 'json find/tail to string! take adapter/leaving "^M^/^M^/"
                    unless all [packet/command = "evaluate" packet/arguments/context = "repl"] [break]
                    value: do packet/arguments/expression
                    respond packet/seq encode 'json make map! reduce ['result mold value]
                ]
                all [
                    count > 1
                    adapter/is-stopped
                    empty? adapter/outstanding
                    equal? last owner-inbox reduce [10 'succeeded 'windows reduce [
                        reduce [1 long-title 'size 400x300 'front []]
                    ]]
                ]
                """);
    }

    @Test
    @DisplayName("debug permission alone does not let a client inspect the app's windows")
    void requiresUseForWindows() {
        pauseWithVariables();
        assertTrue("""
                submit llm-client [10 list-windows with-picture]
                all [
                    empty? adapter/leaving
                    parse llm-inbox [into [integer! 'failed 'reason string!]]
                    find llm-inbox/1/4 "use"
                    true
                ]
                """);
    }

    @Test
    @DisplayName("an unfinished window read fails once when the app continues and its late answer is ignored")
    void cancelsTheWindowRead() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 list-windows]
                pending: empty? owner-inbox
                adapter/hear-event "continued" make map! []
                respond 1 {{"result":"1"}}
                all [
                    pending
                    parse owner-inbox [into [integer! 'failed 'reason "The app continued."]]
                    1 = length? adapter/leaving
                    empty? adapter/outstanding
                ]
                """);
    }

    @Test
    @DisplayName("a running app pauses for one window read, refuses a competing read and continues after the last part")
    void resumesAfterReadingWindows() {
        pauseWithVariables();
        assertTrue("""
                adapter/is-stopped: false
                submit owner-client [10 list-windows]
                submit owner-client [11 list-windows]
                respond 1 {{}}
                adapter/hear-event "stopped" make map! [reason "pause"]
                respond 2 {{"result":"12"}}
                respond 3 encode 'json make map! reduce ['result mold "[windows []]"]
                only-refusal: single? owner-inbox
                respond 4 {{}}
                all [
                    only-refusal
                    not adapter/is-stopped
                    equal? last owner-inbox [10 succeeded windows []]
                    owner-inbox/1/1 = 11
                    owner-inbox/1/2 = 'failed
                    4 = length? adapter/leaving
                    find to string! adapter/leaving/1 {"pause"}
                    find to string! adapter/leaving/4 {"continue"}
                    empty? adapter/outstanding
                ]
                """);
    }

    @Test
    @DisplayName("when a window cannot be drawn the app resumes only from an inspection pause")
    void keepsABreakpointDuringInspection() {
        pauseWithVariables();
        assertTrue("""
                refuse-picture: func [reason] [
                    adapter/is-stopped: false
                    submit owner-client [10 list-windows with-picture]
                    respond adapter/asked {{}}
                    adapter/hear-event "stopped" make map! reduce ['reason reason]
                    adapter/receive make map! reduce [
                        'type "response" 'request_seq adapter/asked 'success false 'message "Cannot paint"
                    ]
                    equal? last owner-inbox [10 failed reason "Cannot paint"]
                ]
                all [
                    refuse-picture "pause"
                    find to string! last adapter/leaving {"continue"}
                    refuse-picture "breakpoint"
                    adapter/is-stopped
                    not find to string! last adapter/leaving {"continue"}
                    empty? adapter/outstanding
                ]
                """);
    }

    @Test
    @DisplayName("a pause that arrives after the ten second window inspection deadline stays visible")
    void ignoresALateInspectionPause() {
        pauseWithVariables();
        assertTrue("""
                adapter/is-stopped: false
                began: now/precise
                submit owner-client [10 list-windows]
                app-windows/poll began + 0:00:09
                still-waiting: empty? owner-inbox
                app-windows/poll began + 0:00:11
                adapter/hear-event "stopped" make map! [reason "pause"]
                all [
                    still-waiting
                    parse owner-inbox [into [integer! 'failed 'reason string!]]
                    adapter/is-stopped
                    empty? adapter/outstanding
                    none? adapter/window-read
                    1 = length? adapter/leaving
                ]
                """);
    }

    @Test
    @DisplayName("an app's window report is data and cannot run a parenthesized expression in the service")
    void refusesInvalidWindowData() {
        pauseWithVariables();
        assertTrue("""
                touched: false
                submit owner-client [10 list-windows]
                data: "[windows [(touched: true)]]"
                respond 1 encode 'json make map! reduce ['result form length? data]
                respond 2 encode 'json make map! reduce ['result mold data]
                all [
                    not touched
                    parse owner-inbox [into [integer! 'failed 'reason string!]]
                    none? adapter/window-read
                    empty? adapter/outstanding
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("only a running app can take steps, with a nonnegative timeout and something to repeat")
    void checksStepRequests() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 perform-steps "click add"]
                adapter/is-stopped: false
                submit owner-client [11 repeat-steps]
                submit owner-client [12 perform-steps "click add" timeout -1]
                submit llm-client [13 perform-steps "click add"]
                all [
                    empty? adapter/leaving
                    find owner-inbox/1/4 "running"
                    find owner-inbox/2/4 "nothing to repeat"
                    find owner-inbox/3/4 "negative"
                    find llm-inbox/1/4 "use"
                    true
                ]
                """);
    }

    @Test
    @DisplayName("a failed step reports its position and reason and leaves nothing to replay")
    void reportsTheFailedStep() {
        beginSteps();
        assertTrue("""
                respond 4 encode 'json make map! reduce [
                    'result mold mold/flat [["steps" "There is no Add button" 3 100]]
                ]
                submit owner-client [11 repeat-steps]
                all [
                    owner-inbox/1/2 = 'failed
                    find owner-inbox/1/4 "3"
                    find owner-inbox/1/4 "There is no Add button"
                    find owner-inbox/2/4 "nothing to repeat"
                    empty? adapter/outstanding
                ]
                """);
    }

    @Test
    @DisplayName("a stop inside a button interrupts the wait and a late steps result does not continue the app")
    void keepsTheStopInsideAStep() {
        beginSteps();
        assertTrue("""
                adapter/hear-event "stopped" make map! [reason "breakpoint"]
                respond 4 encode 'json make map! reduce ['result mold mold/flat [["steps" "" 0 100]]]
                all [
                    parse owner-inbox [into [integer! 'failed 'reason string!]]
                    find owner-inbox/1/4 "stopped"
                    adapter/is-stopped
                    empty? adapter/outstanding
                    4 = length? adapter/leaving
                ]
                """);
    }

    @Test
    @DisplayName("a step timeout ends the wait only once and a late result cannot start another inspection")
    void expiresTheSteps() {
        beginSteps();
        assertTrue("""
                app-windows/poll now/precise + 0:00:04
                respond 4 encode 'json make map! reduce ['result mold mold/flat [["steps" "" 0 100]]]
                all [
                    parse owner-inbox [into [integer! 'failed 'reason string!]]
                    find owner-inbox/1/4 "timed out"
                    empty? adapter/outstanding
                    4 = length? adapter/leaving
                ]
                """);
    }

    private void beginSteps() {
        pauseWithVariables();
        assertTrue("""
                adapter/is-stopped: false
                submit owner-client [10 perform-steps "click add" timeout 3]
                respond 1 {{}}
                adapter/hear-event "stopped" make map! [reason "pause"]
                respond 2 {{"result":"1"}}
                respond 3 {{}}
                all [
                    empty? owner-inbox
                    4 = length? adapter/leaving
                    find to string! adapter/leaving/2 "take-steps"
                    find to string! adapter/leaving/3 {"continue"}
                    find to string! adapter/leaving/4 {"awaitValue"}
                    not adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("a question at a stop uses the selected call and returns its own output and an expandable result")
    void evaluatesInTheSelectedCall() {
        pauseWithVariables();
        assertTrue("""
                adapter/hear-event "output" make map! [output "before"]
                submit owner-client [10 evaluate-code "print sum notes" call 2]
                adapter/hear-event "output" make map! [output "three"]
                adapter/hear-event "output" make map! [output "!"]
                respond 1 {{"result":"[...]","type":"block!","variablesReference":75}}
                adapter/hear-event "output" make map! [output "after"]
                all [
                    parse owner-inbox [into [integer! 'succeeded 'value "[...]" 'type 'block! 'reference integer! 'output "three!"]]
                    owner-inbox/1/1 = 10
                    find to string! adapter/leaving/1 {"frameId":2}
                    find to string! adapter/leaving/1 {"expression":"print sum notes"}
                    find to string! adapter/leaving/1 {"context":"repl"}
                    adapter/is-stopped
                ]
                """);
        assertTrue("""
                submit owner-client reduce [11 'inspect-value owner-inbox/1/8]
                respond 2 {{"variables":[{"name":"1","value":"milk","variablesReference":0}]}}
                equal? last owner-inbox [11 succeeded value "[...]" contents [["1" "milk"]]]
                """);
    }

    @Test
    @DisplayName("a refused question reports the reason and releases the call for another question")
    void reportsTheEvaluationError() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 evaluate-code "missing" target app]
                submit owner-client [11 evaluate-code "1"]
                adapter/receive make map! [type "response" request_seq 1 success #(false) message "missing has no value"]
                submit owner-client [12 evaluate-code "1 + 1"]
                respond 2 {{"result":"2","type":"integer!","variablesReference":0}}
                all [
                    equal? owner-inbox/1 [11 failed reason "The app is already evaluating code."]
                    equal? owner-inbox/2 [10 failed reason "missing has no value"]
                    equal? owner-inbox/3 [12 succeeded value "2" type integer! output ""]
                    find to string! adapter/leaving/2 {"frameId":1}
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("an overdue question interrupts only the evaluation and cannot answer a second time")
    void interruptsAnOverdueQuestion() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 evaluate-code "forever []" timeout 0]
                commands/poll
                respond 1 {{"result":"1","type":"integer!","variablesReference":0}}
                all [
                    equal? owner-inbox [[10 failed reason "The code timed out."]]
                    empty? adapter/outstanding
                    empty? adapter/waiting
                    2 = length? adapter/leaving
                    find to string! adapter/leaving/2 {"pause"}
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("only an explicit app question pauses a running app and continues it even on a code error")
    void asksTheRunningApp() {
        pauseWithVariables();
        assertTrue("""
                adapter/is-stopped: false
                submit owner-client [10 evaluate-code "missing" target app]
                adapter/hear-event "stopped" make map! [reason "pause"]
                adapter/receive make map! [type "response" request_seq 2 success #(false) message "missing has no value"]
                respond 3 {{}}
                all [
                    equal? owner-inbox [[10 failed reason "missing has no value"]]
                    find to string! adapter/leaving/1 {"pause"}
                    find to string! adapter/leaving/2 {"evaluate"}
                    find to string! adapter/leaving/3 {"continue"}
                    not adapter/is-stopped
                    empty? adapter/outstanding
                ]
                """);
    }

    @Test
    @DisplayName("a breakpoint reached before the question stays stopped after the answer")
    void keepsAnInterveningBreakpoint() {
        pauseWithVariables();
        assertTrue("""
                adapter/is-stopped: false
                submit owner-client [10 evaluate-code "1 + 1" target app]
                adapter/hear-event "stopped" make map! [reason "breakpoint"]
                respond 2 {{"result":"2","type":"integer!","variablesReference":0}}
                all [
                    equal? owner-inbox [[10 succeeded value "2" type integer! output ""]]
                    2 = length? adapter/leaving
                    adapter/is-stopped
                    empty? adapter/outstanding
                ]
                """);
    }

    @Test
    @DisplayName("a confined script and its file grants stay inside the app and need a nonnegative timeout")
    void checksConfinedPaths() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-script %../other/main.reb]
                submit owner-client [11 run-script "1" grant [write] folder %../]
                submit owner-client [12 run-script "1" folder %app.reb]
                submit owner-client [13 run-script "1" timeout -1]
                all [
                    equal? owner-inbox [
                        [10 failed reason "Choose a script inside the app."]
                        [11 failed reason "Choose a folder inside the app."]
                        [12 failed reason "Choose a folder inside the app."]
                        [13 failed reason "A timeout cannot be negative."]
                    ]
                    empty? confined/active
                ]
                """);
    }

    private void pauseWithVariables() {
        recordCommands();
        app.answerTo("""
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/is-stopped: true
                respond: func [number json] [
                    adapter/receive make map! reduce [
                        'type "response" 'request_seq number 'success true 'body decode 'json json
                    ]
                ]
                scopes: {{"scopes":[{"name":"Local","variablesReference":50}]}}
                words: {{"variables":[{"name":"sum","value":"3","variablesReference":0},
                    {"name":"notes","value":"[...]","variablesReference":75}]}}
                """);
    }

    @Test
    @DisplayName("a viewer opens a value from a call's local group and sees its named contents")
    void opensAValue() {
        pauseWithVariables();
        assertTrue("""
                submit llm-client [10 list-variables 2]
                respond 1 scopes
                respond 2 words
                answer: last llm-inbox
                answer/2 = 'succeeded
                """);
        assertTrue("""
                group: answer/3/1
                reference: group/2/2/3
                submit llm-client reduce [11 'inspect-value reference]
                respond 3 {{"variables":[{"name":"1","value":"milk","variablesReference":0}]}}
                all [
                    2 = length? group
                    equal? group/1 "Local"
                    equal? group/2/1 ["sum" "3"]
                    equal? copy/part group/2/2 2 ["notes" "[...]"]
                    integer? reference
                    equal? last llm-inbox [11 succeeded value "[...]" contents [["1" "milk"]]]
                    find to string! adapter/leaving/3 "75"
                    true
                ]
                """);
    }

    @Test
    @DisplayName("only a client allowed to run code can change a local word through its requested group reference")
    void changesALocalWord() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 list-variables 1 with-references]
                respond 1 scopes
                respond 2 words
                answer: last owner-inbox
                answer/2 = 'succeeded
                """);
        assertTrue("""
                holder: answer/3/1/3
                submit llm-client reduce [11 'set-variable holder "sum" "1 + 3"]
                submit owner-client reduce [12 'set-variable holder "sum" "1 + 3"]
                respond 3 {{"value":"4","variablesReference":0}}
                all [
                    llm-inbox/1/2 = 'failed
                    equal? last owner-inbox [12 succeeded value "4"]
                    3 = length? adapter/leaving
                    find to string! adapter/leaving/3 "setVariable"
                    find to string! adapter/leaving/3 "50"
                    true
                ]
                """);
    }

    @Test
    @DisplayName("inspecting code uses the chosen call, and a debugger refusal reaches the requester only")
    void inspectsCode() {
        pauseWithVariables();
        assertTrue("""
                submit llm-client [10 inspect-value "sum + 1" call 2]
                respond 1 {{"result":"4","variablesReference":0}}
                submit llm-client [11 inspect-value "missing"]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":2,"success":false,"message":"Missing word"}
                }
                all [
                    equal? llm-inbox [[10 succeeded value "4" contents []] [11 failed reason "Missing word"]]
                    empty? owner-inbox
                    find to string! adapter/leaving/1 {"frameId":2}
                    find to string! adapter/leaving/2 {"frameId":1}
                    true
                ]
                """);
    }

    @Test
    @DisplayName("continuing expires a reference and its pending inspection even if the next stop reuses the number")
    void expiresReferences() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 list-variables 1]
                respond 1 scopes
                respond 2 words
                answer: last owner-inbox
                answer/2 = 'succeeded
                """);
        assertTrue("""
                old: answer/3/1/2/2/3
                submit llm-client reduce [11 'inspect-value old]
                adapter/hear-event "continued" make map! []
                respond 3 words
                submit llm-client [12 list-variables 1]
                adapter/is-stopped: true
                submit owner-client [13 list-variables 1]
                respond 4 scopes
                respond 5 words
                submit llm-client reduce [14 'inspect-value old]
                all [
                    parse llm-inbox [3 into [integer! 'failed 'reason string!]]
                    5 = length? adapter/leaving
                    owner-inbox/2/2 = 'succeeded
                ]
                """);
    }

    @Test
    @DisplayName("clients read independent copies of one stack trace in call order, only while stopped")
    void sharesThePausedCalls() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                submit owner-client [11 list-calls]
                before: last owner-inbox
                adapter/hear-event "stopped" make map! [reason "breakpoint"]
                response: decode 'json {
                    {"type":"response","request_seq":1,"success":true,"body":{"stackFrames":[
                        {"id":1,"name":"save","source":{},"line":7},
                        {"id":2,"name":"main","source":{},"line":12}
                    ]}}
                }
                foreach frame response/body/stackFrames [
                    frame/source/path: to-local-file join notes %start.reb
                ]
                adapter/receive response
                submit owner-client [12 list-calls]
                first-answer: last owner-inbox
                expected: [[1 "save" %start.reb 7] [2 "main" %start.reb 12]]
                correct: equal? first-answer/3 expected
                if correct [clear first-answer/3/1/2]
                submit llm-client [13 list-calls]
                second-answer: last llm-inbox
                adapter/hear-event "continued" make map! []
                submit owner-client [14 list-calls]
                after: last owner-inbox
                all [
                    before/2 = 'failed
                    correct
                    equal? second-answer/3 expected
                    after/2 = 'failed
                    1 = length? adapter/leaving
                ]
                """);
    }

    @Test
    @DisplayName("a run answers at an error with the first call's relative file, line and explanation")
    void answersAtAnError() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/hear-event "stopped" make map! [reason "exception" text "Missing value"]
                response: decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"stackFrames":[{"id":1,"name":"main","source":{},"line":7}]}}
                }
                response/body/stackFrames/1/source/path: to-local-file join notes %start.reb
                adapter/receive response
                commands/poll
                all [
                    equal? last llm-inbox [app-state paused %start.reb 7 reason error "Missing value"]
                    equal? last owner-inbox [
                        10 succeeded app-state [paused %start.reb 7 reason error "Missing value"]
                        output "" load-problems []
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("a negative restart timeout leaves the existing process and the waiting client alone")
    void rejectsRestartBeforeStopping() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app until-output "still here"]
                submit llm-client [11 restart-app timeout -1]
                all [
                    empty? ended
                    1 = length? commands/active
                    'failed = second last llm-inbox
                    'app-output-printed = first last owner-inbox
                ]
                """);
    }

    @Test
    @DisplayName("a file check that times out never returns obsolete output")
    void timesOutWithoutOldOutput() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                commands/poll
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/hear-event "runBegan" make map! [run 1]
                commands/output first commands/active "obsolete"
                clear llm-inbox
                submit llm-client [11 get-app-status timeout 0]
                waiter: first statuses/pending
                waiter/files-deadline: now/precise - 0:00:01
                commands/poll
                submit llm-client [12 get-app-status timeout 0]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":2,"success":true,
                     "body":{"run":2,"hasBegun":false,"problems":["Saved problem"]}}
                }
                waiter: first statuses/pending
                waiter/files-deadline: now/precise - 0:00:01
                commands/poll
                adapter/hear-event "runBegan" make map! [run 2]
                adapter/hear-event "runWaits" make map! []
                commands/poll
                submit llm-client [13 get-app-status]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":3,"success":true,
                     "body":{"run":2,"hasBegun":true,"problems":["Saved problem"]}}
                }
                commands/poll
                all [
                    parse llm-inbox [2 into [integer! 'failed 'reason string!] into ['app-state to end] block!]
                    equal? last llm-inbox [
                        13 succeeded app-state [running place window] output "" load-problems [["Saved problem"]]
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("a refused file check fails promptly and the next answer still has the unread output")
    void keepsOutputAfterRefusal() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                commands/poll
                commands/output first commands/active "unread"
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                clear llm-inbox
                submit llm-client [11 get-app-status]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":false,"message":"Cannot check files"}
                }
                commands/poll
                submit llm-client [12 get-app-status]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":2,"success":true,"body":{"run":1,"hasBegun":true}}
                }
                adapter/hear-event "runWaits" make map! []
                commands/poll
                all [
                    equal? llm-inbox/1 [11 failed reason "Cannot check files"]
                    equal? llm-inbox/2 [12 succeeded app-state [running place window] output "unread" load-problems []]
                    2 = length? llm-inbox
                ]
                """);
    }

    @Test
    @DisplayName("a zero wait still checks the saved files and answers without waiting for more output")
    void checksFilesWithoutWaitingForOutput() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                commands/poll
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/hear-event "runBegan" make map! [run 1]
                clear llm-inbox
                submit llm-client [11 get-app-status timeout 0]
                commands/poll
                unanswered: empty? llm-inbox
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,"body":{"run":1,"hasBegun":true}}
                }
                commands/poll
                all [
                    unanswered
                    equal? llm-inbox/1 [11 succeeded app-state [running place window] output "" load-problems []]
                    1 = length? llm-inbox
                ]
                """);
    }

    @Test
    @DisplayName("a save waits for the requested run, ignoring the old ending and a late stack trace")
    void waitsForTheSavedRun() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                adapter/hear-event "runBegan" make map! [run 1]
                commands/output first commands/active "old"
                adapter/hear-event "runEnded" make map! [run 1 ending "old ending"]
                commands/poll
                clear llm-inbox
                submit llm-client [11 get-app-status]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"run":2,"hasBegun":false,"isOpen":true,"problems":[]}}
                }
                commands/poll
                unanswered: empty? llm-inbox
                adapter/hear-event "runBegan" make map! [run 2]
                adapter/hear-event "runEnded" make map! [run 1 ending "old ending"]
                adapter/hear-event "stopped" make map! [reason "step"]
                adapter/hear-event "continued" make map! []
                adapter/receive decode 'json {
                    {"type":"response","request_seq":2,"success":true,"body":{"stackFrames":[]}}
                }
                commands/output first commands/active "new"
                adapter/hear-event "runWaits" make map! []
                commands/poll
                all [
                    unanswered
                    equal? last llm-inbox [11 succeeded app-state [running place window] output "new" load-problems []]
                ]
                """);
    }

    @Test
    @DisplayName("creating an app answers with its folder only after the jar succeeds")
    void createsAnApp() {
        recordCommands();
        assertTrue("""
                folder: clean-path %fresh/
                submit owner-client reduce [62 'create-app folder 'title "Fresh" 'platforms [linux web]]
                job: first commands/active
                job/look: does [job/process: none job/ended: 0 copy ""]
                commands/poll
                all [
                    equal? first started reduce ["new" to-local-file folder "--title" "Fresh" "--linux" "--web"]
                    equal? owner-inbox reduce [reduce [62 'succeeded folder]]
                ]
                """);
    }

    private void recordLooks() {
        app.answerTo("""
                looks: copy []
                time-of-day: 2030-01-01/12:00:00
                cost-of-scripts: 0:00:00.01
                cost-of-all: 0:00:00.4
                service/clock: does [time-of-day]
                scan-folder: :app-files/scan
                app-files/scan: func [folder /record entries] [
                    append looks reduce [last split-path folder either record ['all] ['scripts]]
                    time-of-day: time-of-day + either record [cost-of-all] [cost-of-scripts]
                    either record [scan-folder/record folder entries] [scan-folder folder]
                ]
                looks-within: func [length [time!] /local ending] [
                    clear looks
                    ending: time-of-day + length
                    while [time-of-day < ending] [
                        service/look-at-files time-of-day
                        time-of-day: time-of-day + 0:00:00.05
                    ]
                    copy looks
                ]
                count: func [kind seen /local total] [
                    total: 0
                    foreach [folder each] seen [if each = kind [total: total + 1]]
                    total
                ]
                """);
    }

    @Test
    @DisplayName("only an app with a client or a run is watched, and one opened again has the files written meanwhile")
    void watchesAppsInUse() {
        recordCommands();
        recordLooks();
        assertTrue("""
                submit llm-client [5 leave-app]
                watched: looks-within 0:00:02
                submit owner-client [6 leave-app]
                left: looks-within 0:00:02
                write %apps/notes/later.reb "three"
                clear owner-inbox
                open-notes owner-client
                listed: find mold owner-inbox "%later.reb"
                submit owner-client [10 run-app timeout 0]
                submit owner-client [11 leave-app]
                running: looks-within 0:00:02
                all [not empty? watched empty? left listed not empty? running]
                """);
    }

    @Test
    @DisplayName("looking at a folder rests the processor for twenty five times as long, and a script is seen between the looks at every file")
    void restsBetweenLooks() {
        recordCommands();
        recordLooks();
        assertTrue("""
                submit llm-client [5 leave-app]
                big: looks-within 0:01:00
                cost-of-all: 0:00:00.001
                looks-within 0:00:20
                small: looks-within 0:00:10
                all [
                    5 <= count 'all big  6 >= count 'all big
                    80 < count 'scripts big
                    15 < count 'all small
                ]
                """);
    }

    @Test
    @DisplayName("an app that had begun when the service joined it is running, and one that has not is still starting")
    void joinsAnAppThatHadBegun() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                statuses/checked owner-client/current-app make map! [run 1 hasBegun #(false)]
                before: owner-client/current-app/state/1
                clear owner-inbox
                statuses/checked owner-client/current-app make map! [run 1 hasBegun #(true)]
                all [
                    before = 'starting
                    owner-client/current-app/state/1 = 'running
                    find mold owner-inbox "app-state running"
                ]
                """);
    }

    @Test
    @DisplayName("an app whose page no browser has is told of with the address to open, at once, until its script begins")
    void tellsWhereToOpenAPage() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                commands/poll
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                clear owner-inbox
                clear llm-inbox
                submit llm-client [11 get-app-status with-run timeout 60]
                adapter/receive decode 'json {
                    {"type":"response","request_seq":1,"success":true,
                     "body":{"run":1,"hasBegun":false,"isOpen":false,"opensAt":"http://127.0.0.1:8460/key/"}}
                }
                commands/poll
                told: mold llm-inbox
                adapter/hear-event "runBegan" make map! [run 1]
                all [
                    find told "11 succeeded app-state [awaiting-browser place window address http://127.0.0.1:8460/key/]"
                    find mold owner-inbox "app-state awaiting-browser"
                    owner-client/current-app/state/1 = 'running
                ]
                """);
    }

    @Test
    @DisplayName("an app that stopped or ended while its files were checked keeps that state")
    void keepsAStopWhileFilesAreChecked() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app timeout 0]
                adapter: owner-client/current-app/debug
                adapter/connection: 'connected
                adapter/is-sending: true
                commands/set-state owner-client/current-app [paused reason request]
                statuses/checked owner-client/current-app make map! [run 1 hasBegun #(true)]
                stopped: owner-client/current-app/state/1
                commands/set-state owner-client/current-app [starting place window]
                statuses/checked owner-client/current-app make map! [run 1 hasBegun #(true) ending "Done"]
                all [stopped = 'paused owner-client/current-app/state/1 = 'ended]
                """);
    }

    private void recordCommands() {
        app.answerTo("""
                started: copy []
                ended: copy []
                end-process: func [pid] [append ended pid]
                commands/launch: func [job words] [
                    append/only started words
                    job/process: length? started
                    job/look: does [copy ""]
                ]
                open-notes owner-client
                open-notes llm-client
                clear owner-inbox
                clear llm-inbox
                """);
    }

    @Test
    @DisplayName("an unknown dialect is refused before reaching the app and a draw check uses the paused call")
    void checksTheDialectAtAStop() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 check-dialect unknown "quit"]
                submit owner-client [11 check-dialect draw "box corner 2x2" target app]
                all [
                    parse owner-inbox [into [integer! 'failed 'reason string!]]
                    single? adapter/leaving
                    find to string! first adapter/leaving "box corner 2x2"
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("a word is one word and help at a breakpoint uses the app's own definition")
    void asksForOneWordAtAStop() {
        pauseWithVariables();
        assertTrue("""
                submit owner-client [10 describe-word "quit append"]
                submit owner-client [11 describe-word "12"]
                submit owner-client [12 describe-word "a/b"]
                submit owner-client [13 describe-word "amount"]
                all [
                    parse owner-inbox [3 into [integer! 'failed 'reason string!]]
                    single? adapter/leaving
                    find to string! first adapter/leaving "help amount"
                    true
                ]
                """);
        assertTrue("""
                adapter/hear-event "output" make map! [output "AMOUNT is an integer!"]
                respond 1 {{"result":"elsewhere","type":"word!","variablesReference":0}}
                all [
                    equal? last owner-inbox [13 succeeded text "AMOUNT is an integer!"]
                    adapter/is-stopped
                ]
                """);
    }

    @Test
    @DisplayName("two dialect descriptions can finish out of order without sending output to other viewers")
    void answersEachDescription() {
        recordCommands();
        assertTrue("""
                other-inbox: copy []
                viewer: service/connect "Observer" [run code] func [message] [record-message other-inbox message]
                open-notes viewer
                clear other-inbox
                clear owner-inbox
                clear llm-inbox
                submit owner-client [10 describe-dialect layout "button"]
                submit viewer [11 describe-dialect text]
                equal? started [["describe-dialect" "layout" "button"] ["describe-dialect" "text"]]
                """);
        assertTrue("""
                first-job: commands/active/1
                second-job: commands/active/2
                commands/output second-job "text notes"
                commands/finish second-job none
                commands/output first-job "a button"
                commands/finish first-job none
                all [
                    empty? llm-inbox
                    equal? owner-inbox [[10 succeeded text "a button"]]
                    equal? other-inbox [[11 succeeded text "text notes"]]
                    empty? commands/active
                ]
                """);
    }

    @Test
    @DisplayName("a package check checks the selected app and answers only the requester")
    void checksTheSelectedAppsPackagingWithoutStartingAPackage() {
        recordCommands();
        assertTrue("""
                clear owner-inbox
                clear llm-inbox
                submit owner-client [10 check-package]
                equal? started reduce [reduce ["package" "--check" to-local-file notes]]
                """);
        assertTrue("""
                job: first commands/active
                commands/output job "app.reb is ready to package."
                commands/finish job none
                all [
                    equal? owner-inbox [[10 succeeded text "app.reb is ready to package."]]
                    empty? llm-inbox
                    empty? commands/active
                ]
                """);
    }

    @Test
    @DisplayName("only an owner can request the live debugger for an app the service has opened")
    void refusesDebugDiscoveryWithoutOwnershipOrARun() {
        assertTrue("""
                open-notes owner-client
                submit owner-client reduce [10 'get-debug-port notes]
                submit owner-client reduce [11 'get-debug-port other]
                submit llm-client reduce [12 'get-debug-port notes]
                all [
                    find/only owner-inbox [10 failed reason "Run this app before attaching a debugger."]
                    equal? last owner-inbox [11 failed reason "Open this app in the dev tools' service first."]
                    equal? last llm-inbox [12 failed reason "get-debug-port requires owner permission"]
                    strict-equal? owner-client/current-app/folder notes
                ]
                """);
    }

    @Test
    @DisplayName("a run, packaging and tests have independent processes, and another client can stop only the run")
    void runsBesideTestsAndPackaging() {
        recordCommands();
        assertTrue("""
                submit owner-client [10 run-app place android device "Pixel"]
                submit owner-client [11 package-app platforms [web] as-service]
                submit owner-client [12 run-tests file %start.reb name "one"]
                submit owner-client [13 package-release]
                submit llm-client [14 stop-app]
                all [
                    3 = length? started
                    equal? started/1 reduce ["run" "--android" "--device" "Pixel" "--debug-port" "0" to-local-file notes]
                    equal? started/2 reduce ["package" "--web" "--service" to-local-file notes]
                    find started/3 "--file"
                    find started/3 "--name"
                    find/only owner-inbox [packaging-started]
                    find/only llm-inbox [tests-started]
                    find/only owner-inbox [app-state starting place android device "Pixel"]
                    find/only owner-inbox [13 failed reason "Packaging is already running."]
                    equal? ended [1]
                    equal? last llm-inbox [14 succeeded]
                ]
                """);
    }

    @Test
    @DisplayName("two apps run independently, restarting reuses the options and shutdown ends both")
    void restartsOneApp() {
        recordCommands();
        assertTrue("""
                submit owner-client [20 run-app place page port 8080]
                submit llm-client reduce [2 'open-app other]
                submit llm-client [21 run-app]
                submit owner-client [22 restart-app]
                before-stop: copy ended
                submit owner-client [23 stop-service]
                all [
                    3 = length? started
                    equal? started/1 started/3
                    equal? last started/2 to-local-file other
                    equal? before-stop [1]
                    equal? sort ended [1 2 3]
                ]
                """);
    }

    @Test
    @DisplayName("a client returning to the app receives its current run and output without starting another process")
    void rejoinsTheRun() {
        recordCommands();
        assertTrue("""
                submit owner-client [70 run-app until-output "ready"]
                submit llm-client [71 leave-app]
                job: first commands/active
                job/look: does [copy "ready^/"]
                commands/poll
                clear llm-inbox
                open-notes llm-client
                all [
                    1 = length? started
                    find/only llm-inbox [app-state running place window]
                    find/only llm-inbox [app-output-printed "ready^/"]
                    find/only owner-inbox [70 succeeded app-state [running place window] output "ready^/" load-problems []]
                    true
                ]
                """);
    }

    @Test
    @DisplayName("stopping tests tells all viewers and answers both the original and the stop request once")
    void stopsTests() {
        recordCommands();
        assertTrue("""
                submit owner-client [80 run-tests]
                submit owner-client [81 stop-tests]
                commands/poll
                all [
                    equal? llm-inbox [[tests-started] [tests-finished passed 0 failed 0 skipped 0]]
                    equal? skip owner-inbox 2 [[80 failed reason "Stopped"] [81 succeeded]]
                    equal? ended [1]
                ]
                """);
    }

    @Test
    @DisplayName("tests are told how long they have, and their own report says that the time ran out")
    void reportsThatTheTimeForTestsRanOut() {
        recordCommands();
        assertTrue("""
                submit owner-client [82 run-tests with-results timeout 5]
                job: first commands/active
                time-to-report: difference job/deadline now/precise
                make-dir/deep first split-path job/results
                write job/results {{"passed": 1, "failed": 0, "timeRanOut": "The 5 seconds ran out.", "notRun": ["tests/b.reb"],
                    "tests": [{"file": "tests/a.reb", "name": "one", "passed": true}]}}
                job/look: does [
                    job/process: none
                    job/ended: 1
                    copy ""
                ]
                commands/poll
                all [
                    equal? "5" select started/1 "--within"
                    time-to-report > 0:00:10
                    equal? last owner-inbox [82 succeeded passed 1 failed 0 skipped 1 time-ran-out "The 5 seconds ran out."
                        results [[test-passed %tests/a.reb name "one"]]]
                ]
                """);
    }

    @Test
    @DisplayName("a command that is stopped because its time ran out says so, with the time it was given")
    void saysWhichTimeRanOut() {
        recordCommands();
        assertTrue("""
                submit owner-client [83 run-tests timeout 5]
                submit owner-client [84 package-app timeout 7]
                foreach job commands/active [job/deadline: now/precise - 0:00:01]
                commands/poll
                all [
                    find/only owner-inbox [83 failed reason
                        "The tests were stopped, because the 5 seconds they were given ran out. That says nothing of whether they pass."]
                    find/only owner-inbox [84 failed reason "Packaging was stopped, because the 7 seconds it was given ran out."]
                    equal? ended [1 2]
                ]
                """);
    }

    @Test
    @DisplayName("package output and the finished files reach both viewers and answer the original number")
    void reportsPackages() {
        recordCommands();
        assertTrue("""
                submit owner-client [30 package-release platforms [linux]]
                job: first commands/active
                job/look: does [
                    job/process: none
                    job/ended: 0
                    ajoin ["made " to-local-file notes/build/jebol/linux/notes.deb newline]
                ]
                commands/poll
                all [
                    find started/1 "--release"
                    find/only llm-inbox [package-created linux %build/jebol/linux/notes.deb]
                    equal? last llm-inbox [packaging-finished]
                    equal? last owner-inbox [30 succeeded [linux %build/jebol/linux/notes.deb]]
                ]
                """);
    }

    @Test
    @DisplayName("a rejected launch leaves the slot free, and a timed out package can be started again")
    void recoversFromFailure() {
        recordCommands();
        assertTrue("""
                saved-launch: :commands/launch
                commands/launch: func [job words] [cause-error 'user 'message "cannot start"]
                submit owner-client [41 package-app]
                commands/launch: :saved-launch
                submit owner-client [42 package-app timeout 1]
                job: first commands/active
                job/deadline: now/precise - 0:00:01
                commands/poll
                submit owner-client [43 package-app]
                submit owner-client [44 stop-packaging]
                all [
                    owner-inbox/1/2 = 'failed
                    equal? ended [1 2]
                    empty? commands/active
                    equal? last owner-inbox [44 succeeded]
                ]
                """);
    }

    private void assertTrue(String source) {
        String result = app.answerTo("true? do [" + source + "]");
        assertThat(result).withFailMessage(() -> app.answerTo("""
                mold reduce [owner-inbox llm-inbox]
                """)).isEqualTo("#(true)");
    }
}
