package dev.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AFileAskedForIsWatchedTest {

    private static final String SAVED_LAST = "last.txt";

    @TempDir
    Path directory;

    private final BlockingQueue<String> changed = new LinkedBlockingQueue<>();
    private ServedFolder served;
    private WatchedFiles watched;

    @BeforeEach
    void watch() throws IOException {
        save("main.reb", "one");
        save("part/x.reb", "one");
        save("notes.txt", "one");
        save(SAVED_LAST, "one");
        served = ServedFolder.at(directory);
        watched = new WatchedFiles(served);
        watched.reportTo(changed::addAll);
        ask("/" + SAVED_LAST);
    }

    @AfterEach
    void stop() throws IOException {
        watched.close();
    }

    private void save(String name, String contents) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private String ask(String path) throws IOException {
        return watched.read(served.locate(path).orElseThrow())
                .map(contents -> new String(contents, StandardCharsets.UTF_8)).orElse("(not there)");
    }

    private void assertNothingElseReported() throws Exception {
        save(SAVED_LAST, "two");
        assertThat(changed.take()).isEqualTo(SAVED_LAST);
        assertThat(changed).isEmpty();
    }

    @Test
    @DisplayName("a file that was asked for is reported once each time it changes")
    void reportsEachChange() throws Exception {
        assertThat(ask("/main.reb")).isEqualTo("one");

        save("main.reb", "two");
        assertThat(changed.take()).isEqualTo("main.reb");
        save("main.reb", "three");
        assertThat(changed.take()).isEqualTo("main.reb");

        assertThat(ask("/main.reb")).isEqualTo("three");
        assertNothingElseReported();
    }

    @Test
    @DisplayName("a look at the files reports what has changed before it returns, and once")
    void looksWhenAsked() throws Exception {
        ask("/main.reb");
        save("main.reb", "two");

        watched.lookNow();

        assertThat(changed).containsExactly("main.reb");
        changed.clear();
        watched.lookNow();
        assertThat(changed).isEmpty();
        assertNothingElseReported();
    }

    @Test
    @DisplayName("a file in a folder below is named by its path from the folder served")
    void namesAFileBelow() throws Exception {
        ask("/part/x.reb");

        save("part/x.reb", "two");

        assertThat(changed.take()).isEqualTo("part/x.reb");
    }

    @Test
    @DisplayName("a file nobody asked for, one saved again as it was and one removed are not changes")
    void reportsNothingElse() throws Exception {
        ask("/main.reb");
        ask("/part/x.reb");

        save("notes.txt", "two");
        save("main.reb", "one");
        Files.delete(directory.resolve("part/x.reb"));

        assertNothingElseReported();
    }

    @Test
    @DisplayName("a file written in pieces is reported with all of it there")
    void reportsTheWholeOfAFileWrittenInPieces() throws Exception {
        ask("/main.reb");

        try (OutputStream writing = Files.newOutputStream(directory.resolve("main.reb"))) {
            writing.write("the first ".getBytes(StandardCharsets.UTF_8));
            writing.flush();
            writing.write("and the rest".getBytes(StandardCharsets.UTF_8));
        }

        String seen;
        do {
            assertThat(changed.take()).isEqualTo("main.reb");
            seen = ask("/main.reb");
        } while (!seen.equals("the first and the rest"));
    }

    @Test
    @DisplayName("a file asked for before it is there is reported when it arrives, its folder with it")
    void reportsAFileThatArrives() throws Exception {
        assertThat(ask("/later/part.reb")).isEqualTo("(not there)");

        save("being-made/part.reb", "here");
        Files.move(directory.resolve("being-made"), directory.resolve("later"));

        assertThat(changed.take()).isEqualTo("later/part.reb");
    }

    @Test
    @DisplayName("a folder removed and made again is still watched")
    void followsAFolderMadeAgain() throws Exception {
        ask("/part/x.reb");
        Files.delete(directory.resolve("part/x.reb"));
        Files.delete(directory.resolve("part"));

        save("part/x.reb", "two");
        assertThat(changed.take()).isEqualTo("part/x.reb");
        save("part/x.reb", "three");
        assertThat(changed.take()).isEqualTo("part/x.reb");
    }
}
