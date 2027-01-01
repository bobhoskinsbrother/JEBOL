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
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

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
    private Path tools;

    @AfterEach
    void closeTheApp() throws IOException, InterruptedException {
        for (Process started : Stream.of(watching, app).filter(Objects::nonNull).toList()) {
            started.destroy();
            started.waitFor();
        }
        Path connection = scratch.resolve("data/dev.jebol.devtools/service/connection.reb");
        if (tools != null && Files.isRegularFile(connection)) {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            Process stopped = withTestHome(new ProcessBuilder(java, "-jar", tools.toString(), "stop-service", "--rebol")
                    .redirectErrorStream(true)).start();
            assertThat(stopped.waitFor(15, TimeUnit.SECONDS)).isTrue();
            assertThat(stopped.exitValue()).as(new String(stopped.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8)).isZero();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (Files.exists(connection) && System.nanoTime() < deadline) {
                Thread.sleep(50);
            }
            assertThat(connection).doesNotExist();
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
        Files.writeString(store.resolve("newer-versions.reb"), "wanted? #(false)");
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
        return withTestHome(new ProcessBuilder(launcher.toString())
                .redirectErrorStream(true).redirectOutput(scratch.resolve("said.txt").toFile())).start();
    }

    private ProcessBuilder withTestHome(ProcessBuilder starting) throws IOException {
        Map<String, String> environment = starting.environment();
        environment.put("HOME", Files.createDirectories(scratch.resolve("home")).toString());
        environment.put("XDG_DATA_HOME", scratch.resolve("data").toString());
        return starting;
    }

    private static boolean savedSettings(WatchService writes, Path settings) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        for (long remaining; (remaining = deadline - System.nanoTime()) > 0; ) {
            WatchKey key = writes.poll(remaining, TimeUnit.NANOSECONDS);
            if (key == null) {
                return false;
            }
            boolean saved = key.pollEvents().stream().anyMatch(event -> settings.getFileName().equals(event.context()));
            key.reset();
            if (saved) {
                return true;
            }
        }
        return false;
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
        tools = findIn(installed, "tools/jebol-devtools.jar");
        assertThat(tools).hasSameBinaryContentAs(Path.of(System.getProperty("jebol.devtoolsJar")));
        Path settings = rememberAnApp();
        watching = new ProcessBuilder("xprop", "-root", "-spy", "_NET_CLIENT_LIST").start();
        try (BufferedReader changes = watching.inputReader(StandardCharsets.UTF_8);
             WatchService writes = settings.getFileSystem().newWatchService()) {
            settings.getParent().register(writes, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_CREATE);
            changes.readLine();
            assertThat(listWindows()).doesNotContain(WINDOW_TITLE);

            app = launch(installed.resolve("bin/devtools"));

            app.onExit().thenRun(() -> stopWaiting(watching, writes));
            waitForWindow(changes);
            assertThat(savedSettings(writes, settings))
                    .as("the workbench restored its remembered app. The launcher said %s",
                            Files.readString(scratch.resolve("said.txt")))
                    .isTrue();
            assertThat(app.isAlive()).isTrue();
            assertThat(scratch.resolve("said.txt")).content().doesNotContain("rror");
        }
    }
}
