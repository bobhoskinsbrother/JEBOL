package dev.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@DisplayName("When the system has no file watches left")
class AChangeIsSeenWithNoWatchesLeftTest {

    @TempDir
    Path directory;

    @TempDir
    Path elsewhere;

    private final BlockingQueue<String> changed = new LinkedBlockingQueue<>();
    private ServedFolder served;
    private WatchedFiles watched;

    @BeforeEach
    void serve() throws IOException {
        save("main.reb", "one");
        served = ServedFolder.at(directory);
        watched = new WatchedFiles(served, (folder, changes) -> {
            throw new IOException("User limit of inotify watches reached");
        });
        watched.reportTo(changed::addAll);
    }

    @AfterEach
    void stop() throws IOException {
        watched.close();
    }

    private void save(String name, String contents) throws IOException {
        Path written = Files.writeString(elsewhere.resolve(name), contents);
        Files.move(written, directory.resolve(name),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    @Test
    @DisplayName("a file is still given, and each change to it is still reported once")
    void reportsEachChange() throws Exception {
        assertThat(watched.read(served.locate("/main.reb").orElseThrow())).isPresent();

        save("main.reb", "two");
        assertThat(changed.take()).isEqualTo("main.reb");
        save("main.reb", "three");
        assertThat(changed.take()).isEqualTo("main.reb");

        assertThat(changed).isEmpty();
    }

    @Test
    @DisplayName("a file asked for before it is there is reported when it arrives")
    void reportsAFileThatArrives() throws Exception {
        assertThat(watched.read(served.locate("/later.reb").orElseThrow())).isEmpty();

        save("later.reb", "here");

        assertThat(changed.take()).isEqualTo("later.reb");
    }

    @Test
    @DisplayName("a file added to an app that is packaged is reported")
    void reportsAFileThatIsAdded() throws Exception {
        assertThat(watched.listPackaged()).contains("main.reb");

        save("added.reb", "here");

        assertThat(changed.take()).isEqualTo("added.reb");
    }
}
