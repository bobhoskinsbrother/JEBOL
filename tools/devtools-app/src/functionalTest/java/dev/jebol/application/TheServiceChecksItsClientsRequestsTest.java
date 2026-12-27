package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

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
                request-name: 'unknown
                record-message: func [inbox message] [
                    either integer? first message [
                        unless messages/is-answer request-name message [cause-error 'user 'message "Invalid answer"]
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
                    request-name: either word? request/2 [request/2] ['unknown]
                    service/take-message client messages/write-message request
                ]
                notes: dirize clean-path %apps/notes/
                other: dirize clean-path %apps/other/
                open-notes: func [client] [submit client reduce [1 'open-app notes]]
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

    private void assertTrue(String source) {
        String result = app.answerTo("true? do [" + source + "]");
        assertThat(result).withFailMessage(() -> app.answerTo("""
                mold reduce [owner-inbox llm-inbox]
                """)).isEqualTo("#(true)");
    }
}
