package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchService;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Tag("opens-a-real-window")
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "a .deb is Linux's, and xprop asks an X server")
class TheInstalledAppOpensItsWindowEndToEndTest {

    private static final String INSTALLED = "opt/dev.jebol.devtools";
    private static final String WINDOW_TITLE = """
            "JEBOL Devtools":""";
    private static final String A_WINDOW_CLOSED = "Bad Window";

    @TempDir
    Path scratch;

    private Process watching;
    private Process app;

    @AfterEach
    void closeTheApp() throws InterruptedException {
        for (Process started : Stream.of(watching, app).filter(Objects::nonNull).toList()) {
            started.destroy();
            started.waitFor();
        }
    }

    private static String run(String... command) throws IOException, InterruptedException {
        Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + output).isZero();
        return output;
    }

    private Path rememberAnApp() throws IOException {
        Path remembered = Files.createDirectories(scratch.resolve("remembered"));
        Files.writeString(remembered.resolve("app.reb"), "title: {Remembered}");
        Files.writeString(remembered.resolve("main.reb"), "print 1");
        Path store = Files.createDirectories(scratch.resolve("data/dev.jebol.devtools"));
        return Files.writeString(store.resolve("devtools-settings.reb"), "folders [%" + remembered + "/]");
    }

    private static void stopWaiting(Process watching, WatchService writes) {
        watching.destroy();
        try {
            writes.close();
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        }
    }

    private Path unpackDeb() throws IOException, InterruptedException {
        try (Stream<Path> made = Files.list(Path.of(System.getProperty("jebol.devtoolsPackages")))) {
            Path deb = made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
            run("dpkg-deb", "-x", deb.toString(), scratch.toString());
        }
        return scratch.resolve(INSTALLED);
    }

    private static Path findIn(Path folder, String name) throws IOException {
        try (Stream<Path> inside = Files.walk(folder)) {
            return inside.filter(path -> path.endsWith(name)).findFirst().orElseThrow();
        }
    }

    private Process launch(Path launcher) throws IOException {
        ProcessBuilder starting = new ProcessBuilder(launcher.toString())
                .redirectErrorStream(true).redirectOutput(scratch.resolve("said.txt").toFile());
        Map<String, String> environment = starting.environment();
        environment.put("HOME", Files.createDirectories(scratch.resolve("home")).toString());
        environment.put("XDG_DATA_HOME", scratch.resolve("data").toString());
        return starting.start();
    }

    private static String listWindows() throws IOException, InterruptedException {
        while (true) {
            Process listing = new ProcessBuilder("xwininfo", "-root", "-tree").redirectErrorStream(true).start();
            String listed = new String(listing.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (listing.waitFor() == 0) {
                return listed;
            }
            assertThat(listed).as("windows are listed, unless one closes while they are").contains(A_WINDOW_CLOSED);
        }
    }

    private void waitForWindow(BufferedReader changes) throws IOException, InterruptedException {
        while (!listWindows().contains(WINDOW_TITLE)) {
            assertThat(changes.readLine())
                    .as("the app ended with no window, having said " + Files.readString(scratch.resolve("said.txt")))
                    .isNotNull();
        }
    }

    @Test
    @DisplayName("the .deb made by the dev tools carries them, opens its window with the app that was open last, and keeps its settings")
    void theInstalledAppOpens() throws Exception {
        Path installed = unpackDeb();
        assertThat(findIn(installed, "tools/jebol-devtools.jar"))
                .hasSameBinaryContentAs(Path.of(System.getProperty("jebol.devtoolsJar")));
        Path settings = rememberAnApp();
        watching = new ProcessBuilder("xprop", "-root", "-spy", "_NET_CLIENT_LIST").start();
        try (BufferedReader changes = watching.inputReader(StandardCharsets.UTF_8);
             WatchService writes = settings.getFileSystem().newWatchService()) {
            settings.getParent().register(writes, StandardWatchEventKinds.ENTRY_MODIFY);
            changes.readLine();
            assertThat(listWindows()).doesNotContain(WINDOW_TITLE);

            app = launch(installed.resolve("bin/devtools"));

            app.onExit().thenRun(() -> stopWaiting(watching, writes));
            waitForWindow(changes);
            assertThatCode(writes::take)
                    .as("the app ended without keeping its settings, having said "
                            + Files.readString(scratch.resolve("said.txt")))
                    .doesNotThrowAnyException();
            assertThat(app.isAlive()).isTrue();
            assertThat(scratch.resolve("said.txt")).content().doesNotContain("rror");
        }
    }
}
