package dev.jebol.android.unit;

import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import dev.jebol.android.CarriedApp;
import dev.jebol.android.FetchedFiles;
import dev.jebol.android.fixtures.StandInDevServer;
import dev.jebol.domain.host.FilePort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static dev.jebol.android.fixtures.StandInDevServer.LIST;
import static dev.jebol.android.fixtures.StandInDevServer.checksum;

@Timeout(60)
class TheAppIsFetchedFromADevServerTest {

    private static final byte[] EVERY_BYTE = new byte[256];

    static {
        for (int at = 0; at < EVERY_BYTE.length; at++) {
            EVERY_BYTE[at] = (byte) at;
        }
    }

    @TempDir
    private Path directory;
    private Path folder;
    private StandInDevServer server;

    @BeforeEach
    void start() {
        folder = directory.resolve("fetched");
        server = new StandInDevServer();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String line(String address, byte[] contents) {
        return checksum(contents) + " " + address + "\n";
    }

    private void serve(String address, byte[] contents) {
        server.give("/" + address, contents);
    }

    private void list(String... lines) {
        server.give(LIST, bytes(String.join("", lines)));
    }

    private Optional<FetchedFiles> fetch() {
        return FetchedFiles.fetch(server.port(), folder);
    }

    private List<String> filesAskedFor() {
        return server.asked().stream()
                .filter(asked -> asked.startsWith("/") && !asked.equals(LIST)).collect(Collectors.toList());
    }

    private List<String> heldInFolder() throws IOException {
        try (Stream<Path> held = Files.list(folder)) {
            return held.map(file -> file.getFileName().toString()).collect(Collectors.toList());
        }
    }

    @Test
    @DisplayName("every file the server lists is fetched as it is, whatever bytes and name it has")
    void fetchesEachFile() {
        String spaced = "words/fi%20n%C3%AE+%25.txt";
        serve("main.reb", bytes("print 1"));
        serve("picture.png", EVERY_BYTE);
        serve("nothing.txt", new byte[0]);
        serve(spaced, bytes("words"));
        list(line("main.reb", bytes("print 1")), line("nothing.txt", new byte[0]),
                line("picture.png", EVERY_BYTE), line(spaced, bytes("words")));

        FetchedFiles fetched = fetch().orElseThrow();

        assertThat(fetched.names())
                .containsExactly("main.reb", "nothing.txt", "picture.png", "words/fi n\u00EE+%.txt");
        assertThat(fetched.read("main.reb")).isEqualTo(bytes("print 1"));
        assertThat(fetched.read("picture.png")).isEqualTo(EVERY_BYTE);
        assertThat(fetched.read("nothing.txt")).isEmpty();
        assertThat(fetched.read("words/fi n\u00EE+%.txt")).isEqualTo(bytes("words"));
        assertThat(server.asked()).contains("Host: 127.0.0.1:" + server.port());
    }

    @Test
    @DisplayName("only what has changed is asked for again, and a file that has gone is the app's no more")
    void fetchesWhatChanged() throws IOException {
        server.giveApp(Map.of("main.reb", "print 1", "words.txt", "words", "old.txt", "old"));
        fetch();
        server.forgetAsked();
        server.giveApp(Map.of("main.reb", "print 2", "words.txt", "words"));

        FetchedFiles fetched = fetch().orElseThrow();

        assertThat(filesAskedFor()).containsExactly("/main.reb");
        assertThat(fetched.names()).containsExactly("main.reb", "words.txt");
        assertThat(fetched.read("main.reb")).isEqualTo(bytes("print 2"));
        assertThat(fetched.read("words.txt")).isEqualTo(bytes("words"));
        assertThat(heldInFolder()).containsExactlyInAnyOrder(
                "list", checksum(bytes("print 2")), checksum(bytes("words")));
    }

    @Test
    @DisplayName("a script still running from the files before a fetch is refused one that has gone, and does not end the app")
    void refusesAFileSinceDeleted() {
        server.giveApp(Map.of("main.reb", "print 1"));
        FilePort before = CarriedApp.read().withFiles(fetch().orElseThrow()).asFiles();
        server.giveApp(Map.of("main.reb", "print 2"));
        fetch();

        assertThatThrownBy(() -> before.readBytes("main.reb")).isInstanceOf(FilePort.Denied.class)
                .hasMessageContaining("cannot read main.reb");
    }

    @Test
    @DisplayName("a file saved or deleted after it was listed is had as it is by then")
    void hasAFileChangedSinceTheList() {
        serve("main.reb", bytes("print 2"));
        list(line("gone.txt", bytes("gone")), line("main.reb", bytes("print 1")));

        FetchedFiles fetched = fetch().orElseThrow();

        assertThat(fetched.names()).containsExactly("main.reb");
        assertThat(fetched.read("main.reb")).isEqualTo(bytes("print 2"));
    }

    @Test
    @DisplayName("what was fetched last is there for a script fired later, until it is forgotten")
    void isThereLater() {
        server.giveApp(Map.of("main.reb", "print 1"));
        assertThat(FetchedFiles.lastFetched(folder)).isEmpty();
        fetch();
        server.close();

        FetchedFiles later = FetchedFiles.lastFetched(folder).orElseThrow();
        assertThat(later.names()).containsExactly("main.reb");
        assertThat(later.read("main.reb")).isEqualTo(bytes("print 1"));

        FetchedFiles.forget(folder);
        assertThat(FetchedFiles.lastFetched(folder)).isEmpty();
        assertThat(folder).doesNotExist();
        FetchedFiles.forget(folder);
    }

    @Test
    @DisplayName("with nothing listening there, nothing is fetched and nothing already fetched is lost")
    void findsNoServer() {
        server.giveApp(Map.of("main.reb", "print 1"));
        fetch();
        server.close();

        assertThat(fetch()).isEmpty();
        assertThat(FetchedFiles.lastFetched(folder).orElseThrow().names()).containsExactly("main.reb");
    }

    @Test
    @DisplayName("something else listening there is not taken for a dev server, and neither is one that stops partway")
    void refusesAnotherServer() {
        assertThat(fetch()).as("no list").isEmpty();

        for (String another : List.of("<!doctype html>\n<p>hello", "", "main.reb\n", "0123 main.reb\n",
                line("%zz", EVERY_BYTE))) {
            list(another);
            assertThat(fetch()).as(another).isEmpty();
        }

        server.answerWith(LIST, "HTTP/1.1 200 OK\r\nContent-Length: 500\r\n\r\n",
                bytes(line("main.reb", EVERY_BYTE)));
        assertThat(fetch()).as("a list cut short").isEmpty();

        server.answerWith(LIST, "SSH-2.0-OpenSSH_10.2\r\n", new byte[0]);
        assertThat(fetch()).as("no http at all").isEmpty();

        list(line("main.reb", EVERY_BYTE));
        server.answerWith("/main.reb", "HTTP/1.1 200 OK\r\nContent-Length: 256\r\n\r\n", bytes("half"));
        assertThat(fetch()).as("a file cut short").isEmpty();
        assertThat(FetchedFiles.lastFetched(folder)).isEmpty();
    }

    @Test
    @DisplayName("fetched files stand where the carried ones do, with the package's entry, and only names that were listed")
    void standsWhereTheCarriedFilesDo() {
        server.giveApp(Map.of("main.reb", "print 1", "words/one.txt", "one"));

        CarriedApp app = CarriedApp.read().withFiles(fetch().orElseThrow());
        FilePort files = app.asFiles();

        assertThat(app.entry()).isEqualTo(CarriedApp.read().entry()).isEqualTo("main.reb");
        assertThat(app.readEntry()).contains("print 1");
        assertThat(files.readBytes("words/one.txt")).isEqualTo(bytes("one"));
        assertThat(files.listFileNames("/")).containsExactly("main.reb", "words/");
        assertThat(files.exists("../list")).isFalse();
        assertThat(files.exists("list")).isFalse();
    }

    @Test
    @DisplayName("an app whose entry script has gone from the folder has none to start with")
    void hasNoEntry() {
        server.giveApp(Map.of("words.txt", "words"));

        assertThat(CarriedApp.read().withFiles(fetch().orElseThrow()).readEntry()).isEmpty();
    }

    @Test
    @DisplayName("they are kept where Android empties them when a package is installed, apart from the app's own files")
    void isKeptApart() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path kept = FetchedFiles.folder(context);

        assertThat(kept.getParent()).isEqualTo(context.getCodeCacheDir().toPath());
        assertThat(kept.startsWith(context.getFilesDir().toPath())).isFalse();
    }
}
