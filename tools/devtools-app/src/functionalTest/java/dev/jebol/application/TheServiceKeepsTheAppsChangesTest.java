package dev.jebol.application;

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

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheServiceKeepsTheAppsChangesTest {

    @TempDir
    Path scratch;
    private Path folder;
    private TheDevtoolsApp app;

    @BeforeEach
    void startService() throws IOException {
        folder = Files.createDirectories(scratch.resolve("my app"));
        Files.writeString(folder.resolve("app.reb"), "title: {Notes}");
        Files.writeString(folder.resolve("main.reb"), """
                one
                two
                three
                """);
        app = TheDevtoolsApp.copiedIntoOnTheWholeMachine(scratch).load("service.reb");
        app.answerTo("""
                inbox: copy []
                others: copy []
                names: make map! []
                record: func [box item] [
                    unless either integer? item/1 [messages/is-answer select names item/1 item] [messages/is-event item] [
                        cause-error 'user 'message "Bad message"
                    ]
                    append/only box item
                ]
                owner: service/connect "Window" 'all func [item] [record inbox item]
                viewer: service/connect "Viewer" [run] func [item] [record others item]
                ask: func [client request] [
                    put names request/1 request/2
                    service/take-message client messages/write-message request
                ]
                open-notes: func [client] [ask client reduce [1 'open-app clean-path %my%20app/]]
                changes: func [box] [
                    foreach item reverse copy box [if item/1 = 'changed-files [return item]]
                    []
                ]
                """);
    }

    @Test
    @DisplayName("a save reaches both viewers with line counts and hunks until the owner starts a new session")
    void sharesChangesUntilReset() throws IOException {
        app.answerTo("open-notes owner  first-list: changes inbox");
        Files.writeString(folder.resolve("main.reb"), "one\nreplaced\nthree\n");
        check("""
                service/watch-files
                open-notes viewer
                ask viewer [2 get-changes %main.reb context 0]
                answer: last others
                ask viewer [3 start-session]
                denied: last others
                ask owner [4 get-changes]
                all [
                    parse first-list ['changed-files 'since date! into []]
                    equal? changes inbox changes others
                    equal? last changes others [[%main.reb modified added 1 removed 1]]
                    equal? first-list/3 pick changes others 3
                    equal? answer [2 succeeded [[%main.reb [[old-line 2 new-line 2 lines [removed "two" added "replaced"]]]]]]
                    denied/2 = 'failed
                    equal? last inbox [4 succeeded [[%main.reb [[old-line 1 new-line 1 lines [
                        unchanged "one" removed "two" added "replaced" unchanged "three"
                    ]]]]]]
                ]
                """);
        check("""
                ask owner [5 start-session]
                ask viewer [6 get-changes]
                all [
                    equal? last inbox [5 succeeded]
                    equal? last changes others []
                    equal? last others [6 succeeded []]
                ]
                """);
        assertThat(Files.readString(folder.resolve("main.reb"))).isEqualTo("one\nreplaced\nthree\n");
        assertThat(folder.resolve(".git")).doesNotExist();
    }

    @Test
    @DisplayName("a binary, an added file with spaces and a deletion are listed without private files or build output")
    void excludesKeysAndIgnoredFiles() throws Exception {
        Files.writeString(folder.resolve(".gitignore"), "private.txt\n!*.jks\n");
        app.answerTo("open-notes owner");
        for (String file : List.of("private.txt", "secret.jks", ".env", "android-signing.properties",
                "build/built.reb", ".jebol/key", "node_modules/installed.js")) {
            Path path = folder.resolve(file);
            Files.createDirectories(path.getParent());
            Files.writeString(path, "never record this");
        }
        Files.write(folder.resolve("a.bin"), new byte[]{0, 1, 2});
        Files.writeString(folder.resolve("my file.txt"), "added");
        Files.delete(folder.resolve("main.reb"));
        check("""
                service/watch-files
                ask owner [2 get-changes %a.bin]
                all [
                    equal? last changes inbox [
                        [%a.bin created] [%main.reb deleted added 0 removed 3] [%my%20file.txt created added 1 removed 0]
                    ]
                    equal? last inbox [2 succeeded [[%a.bin []]]]
                ]
                """);
        String secret = git("hash-object", "--no-filters", "secret.jks");
        try (var files = Files.walk(scratch.resolve("data"))) {
            assertThat(files.filter(path -> path.endsWith(Path.of("objects", secret.substring(0, 2), secret.substring(2)))))
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("a text file saved on its own updates every viewer once, with no script list event")
    void watchesMoreThanScripts() throws IOException {
        app.answerTo("""
                open-notes owner
                open-notes viewer
                clear inbox
                clear others
                """);
        Files.writeString(folder.resolve("notes.txt"), "a note");
        check("""
                service/watch-files
                service/watch-files
                all [
                    1 = length? inbox
                    equal? inbox others
                    equal? last changes others [[%notes.txt created added 1 removed 0]]
                ]
                """);
    }

    @Test
    @DisplayName("a bad path or negative context cannot reset the changes or read outside the app")
    void refusesInvalidRequests() throws IOException {
        app.answerTo("open-notes owner  clear inbox");
        Files.writeString(folder.resolve("notes.txt"), "a note");
        check("""
                ask owner [2 get-changes %../config]
                ask owner [3 get-changes context -1]
                ask owner [4 get-changes %notes.txt]
                all [
                    inbox/1/2 = 'failed
                    inbox/2/2 = 'failed
                    equal? last inbox [4 succeeded [[%notes.txt [[old-line 0 new-line 1 lines [added "a note"]]]]]]
                ]
                """);
    }

    @Test
    @DisplayName("the app's own commits and index survive, and hostile user git settings cannot hide a change")
    void leavesTheAppsRepositoryAlone() throws Exception {
        git("init");
        git("add", "main.reb");
        git("commit", "-m", "Original");
        Files.writeString(scratch.resolve("ignore"), "main.reb\n");
        Files.writeString(scratch.resolve("config"), "[core]\nexcludesFile = " +
                scratch.resolve("ignore").toString().replace('\\', '/') + "\nautocrlf = true\n");
        app.answerTo("""
                set-env "GIT_CONFIG_GLOBAL" to-local-file clean-path %config
                open-notes owner
                """);
        Files.writeString(folder.resolve("main.reb"), "committed\n");
        git("add", "main.reb");
        git("commit", "-m", "Changed");
        byte[] index = Files.readAllBytes(folder.resolve(".git/index"));
        check("""
                ask owner [2 get-changes]
                answer: last inbox
                all [answer/2 = 'succeeded answer/3/1/1 = %main.reb]
                """);
        assertThat(Files.readAllBytes(folder.resolve(".git/index"))).isEqualTo(index);
        assertThat(git("log", "-1", "--format=%s")).isEqualTo("Changed");
    }

    @Test
    @DisplayName("missing git leaves the app usable and explains why its changes are unavailable")
    void explainsMissingGit() {
        check("""
                set-env "PATH" to-local-file what-dir
                open-notes owner
                event: changes inbox
                ask owner [2 get-changes]
                answer: last inbox
                ask owner [3 read-file %main.reb]
                all [
                    parse event ['changed-files 'unavailable 'reason string!]
                    equal? answer reduce [2 'failed 'reason event/4]
                    'succeeded = second last inbox
                ]
                """);
    }

    private String git(String... words) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-c", "user.name=Tester", "-c", "user.email=test@example.com",
                "-c", "commit.gpgsign=false", "-c", "core.hooksPath=" + scratch.resolve("no-hooks")));
        command.addAll(List.of(words));
        Process git = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true).start();
        String text = new String(git.getInputStream().readAllBytes()).strip();
        assertThat(git.waitFor()).as(text).isZero();
        return text;
    }

    private void check(String body) {
        assertThat(app.answerTo("true? do [" + body + "]"))
                .as(() -> app.answerTo("mold reduce [inbox others]")).isEqualTo("#(true)");
    }
}
