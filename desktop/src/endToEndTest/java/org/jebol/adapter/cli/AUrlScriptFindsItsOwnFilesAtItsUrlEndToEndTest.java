package org.jebol.adapter.cli;

import org.jebol.tls.LocalTlsServer;
import org.jebol.tls.LocalTlsServer.Identity;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AUrlScriptFindsItsOwnFilesAtItsUrlEndToEndTest {

    private static final String ANOTHER_PAGE = "Rebol []\nprint {a page the server has not got}\n";

    @TempDir
    Path directory;

    private final TestCertificates fixtures = new TestCertificates();
    private final Map<String, String> served = new ConcurrentHashMap<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private LocalTlsServer server;

    private record Ran(int exitStatus, String printed, String reported) {
    }

    @BeforeEach
    void serve() throws Exception {
        String authority = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(fixtures.readTheDer("test-root"));
        Files.writeString(directory.resolve("authorities.pem"),
                "-----BEGIN CERTIFICATE-----\n" + authority + "\n-----END CERTIFICATE-----\n");
        server = new LocalTlsServer(new Identity(fixtures.chain("localhost-rsa", "test-intermediate"),
                fixtures.readTheKey("localhost-rsa-key", "RSA")), "TLSv1.3", path -> {
            asked.add(path);
            return served.getOrDefault(path, ANOTHER_PAGE);
        });
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private Ran runMain(String source) {
        return runMain(source, List.of());
    }

    private Ran runMainAllowedEverything(String source) {
        return runMain(source, List.of("-s"));
    }

    private Ran runMain(String source, List<String> switches) {
        served.put("/app/main.reb", source);
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        ByteArrayOutputStream reported = new ByteArrayOutputStream();
        List<String> arguments = new ArrayList<>(switches);
        arguments.addAll(List.of(Repl.CAFILE_SWITCH, directory.resolve("authorities.pem").toString(),
                Repl.DATA_SWITCH, directory.resolve("kept").toString(),
                "https://localhost:" + server.port() + "/app/main.reb"));
        int status = Repl.runCommandLine(
                arguments.toArray(String[]::new),
                new PrintStream(printed, true, StandardCharsets.UTF_8),
                new PrintStream(reported, true, StandardCharsets.UTF_8),
                directory.toString());
        return new Ran(status, printed.toString(StandardCharsets.UTF_8), reported.toString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("DO of a relative file runs the one beside the script at its url")
    void runsTheFileBesideIt() {
        served.put("/app/part.reb", "Rebol []\nprint {the part at the url}\n");

        Ran ran = runMain("""
                Rebol []
                do %part.reb
                """);

        assertThat(ran.printed()).isEqualTo("the part at the url\n");
        assertThat(ran.exitStatus()).isZero();
    }

    @Test
    @DisplayName("LOAD, READ, IMPORT and a file in NEEDS find it there too")
    void everyWayFindsIt() {
        served.put("/app/data/list.reb", "[one two]\n");
        served.put("/app/words.txt", "from the url");
        served.put("/app/lib.reb", "Rebol [type: module name: lib-part]\nexport imported: {imported}\n");
        served.put("/app/needed.reb", "Rebol [type: module name: needed-part]\nexport needed: {needed}\n");

        Ran ran = runMain("""
                Rebol [needs: %needed.reb]
                print needed
                probe load %data/list.reb
                print read/string %words.txt
                import %lib.reb
                print imported
                """);

        assertThat(ran.printed()).isEqualTo("needed\n[one two]\nfrom the url\nimported\n");
        assertThat(ran.reported()).isEmpty();
    }

    @Test
    @DisplayName("a script below the root counts its own relative files from its own url")
    void countsFromItsOwnUrl() {
        served.put("/app/inner/first.reb", "Rebol []\ndo %second.reb\ndo %../shared.reb\n");
        served.put("/app/inner/second.reb", "Rebol []\nprint {inner second}\n");
        served.put("/app/shared.reb", "Rebol []\nprint {shared}\n");

        Ran ran = runMain("""
                Rebol []
                do %inner/first.reb
                do %shared.reb
                """);

        assertThat(ran.printed()).isEqualTo("inner second\nshared\nshared\n");
    }

    @Test
    @DisplayName("a script on this machine cannot stand in for the one at the url")
    void codeIsOnlyTheUrls() throws IOException {
        Files.writeString(directory.resolve("part.reb"), "Rebol []\nprint {the part on this machine}\n");
        served.put("/app/part.reb", "Rebol []\nprint {the part at the url}\n");

        Ran ran = runMainAllowedEverything("""
                Rebol []
                do %part.reb
                print either error? try [write %part.reb {changed}] ["refused"] ["written"]
                """);

        assertThat(ran.printed()).isEqualTo("the part at the url\nrefused\n");
        assertThat(directory.resolve("part.reb")).content().contains("on this machine");
    }

    @Test
    @DisplayName("what it writes stays on this machine, and it reads its own copy back")
    void readsItsOwnCopyBack() {
        served.put("/app/notes.txt", "the url's notes");

        Ran ran = runMainAllowedEverything("""
                Rebol []
                print read/string %notes.txt
                write %notes.txt {my notes}
                print read/string %notes.txt
                """);

        assertThat(ran.printed()).isEqualTo("the url's notes\nmy notes\n");
        assertThat(directory.resolve("notes.txt")).hasContent("my notes");
    }

    @Test
    @DisplayName("with no security switch it reads its own files, and the folder it was started in is not its to change")
    void hasNoRightsToTheFolderItWasStartedIn() throws IOException {
        served.put("/app/notes.txt", "the url's notes");
        Files.writeString(directory.resolve("mine.txt"), "mine");

        Ran ran = runMain("""
                Rebol []
                print read/string %notes.txt
                foreach attempted [[write %notes.txt {changed}] [write %mine.txt {changed}] [delete %mine.txt]] [
                    e: try attempted
                    print e/id
                ]
                """);

        assertThat(ran.printed()).isEqualTo("the url's notes\nsecurity\nsecurity\nsecurity\n");
        assertThat(directory.resolve("mine.txt")).hasContent("mine");
        assertThat(directory.resolve("notes.txt")).doesNotExist();
    }

    @Test
    @DisplayName("a path that climbs above the root is refused with an error it can catch, and nothing is asked for")
    void cannotClimbAboveItsRoot() {
        served.put("/secret.reb", "Rebol []\nprint {outside the root}\n");
        served.put("/app/inner/climbs.reb", """
                Rebol []
                e: try [do %../../secret.reb]
                print [e/id e/arg1]
                """);

        Ran ran = runMain("""
                Rebol []
                foreach attempted [[do %../secret.reb] [load %../secret.reb] [read %../secret.reb] [import %../secret.reb]] [
                    e: try attempted
                    print [e/id e/arg1]
                ]
                do %inner/climbs.reb
                """);

        String refusal = "security https://localhost:" + server.port() + "/secret.reb\n";
        assertThat(ran.printed()).isEqualTo(refusal.repeat(5));
        assertThat(asked).doesNotContain("/secret.reb");
    }

    @Test
    @DisplayName("a url it writes out in full is its own choice, above the root or not")
    void aWholeUrlIsLeftAlone() {
        served.put("/above.reb", "Rebol []\nprint {asked for by its url}\n");

        Ran ran = runMain("""
                Rebol []
                do https://localhost:%d/above.reb
                """.formatted(server.port()));

        assertThat(ran.printed()).isEqualTo("asked for by its url\n");
    }
}
