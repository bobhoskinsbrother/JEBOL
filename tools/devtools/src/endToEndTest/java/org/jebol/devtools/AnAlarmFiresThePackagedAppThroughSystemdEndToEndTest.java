package org.jebol.devtools;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "an alarm on Linux is a systemd user timer")
class AnAlarmFiresThePackagedAppThroughSystemdEndToEndTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final Path USER_UNITS = Path.of(System.getProperty("user.home"), ".config/systemd/user");

    @TempDir
    Path scratch;

    private Process app;

    @AfterEach
    void stopTheAppAndItsTimers() throws Exception {
        if (app != null) {
            app.destroyForcibly();
        }
        try (Stream<Path> units = Files.list(USER_UNITS)) {
            for (Path unit : units.filter(path -> path.getFileName().toString()
                    .startsWith("jebol-" + TheExampleApp.IDENTITY + "-")).toList()) {
                new ProcessBuilder("systemctl", "--user", "disable", "--now", unit.getFileName().toString())
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
                Files.delete(unit);
            }
        }
    }

    private Path packagedLauncher(String main, Map<String, String> scripts) throws IOException, InterruptedException {
        TheExampleApp example = TheExampleApp.copiedInto(scratch);
        Files.writeString(example.directory().resolve("main.reb"), main);
        for (Map.Entry<String, String> script : scripts.entrySet()) {
            Files.writeString(example.directory().resolve(script.getKey()), script.getValue());
        }
        example.run("packageDeb");
        Path deb;
        try (Stream<Path> made = Files.list(example.directory().resolve("build/jebol/linux/package"))) {
            deb = made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
        Path root = scratch.resolve("root");
        Process unpacking = new ProcessBuilder("dpkg-deb", "-x", deb.toString(), root.toString()).start();
        assertThat(unpacking.waitFor()).isZero();
        return root.resolve("opt/" + TheExampleApp.IDENTITY + "/bin/notes");
    }

    private Process start(Path launcher) throws IOException {
        return new ProcessBuilder(launcher.toString()).redirectErrorStream(true).start();
    }

    private static Path theAppsStore() {
        String dataHome = System.getenv("XDG_DATA_HOME");
        Path data = dataHome != null && dataHome.startsWith("/")
                ? Path.of(dataHome)
                : Path.of(System.getProperty("user.home"), ".local/share");
        return data.resolve(TheExampleApp.IDENTITY);
    }

    @Test
    @DisplayName("an alarm the running app sets fires through a systemd user timer, runs its script in the app, and arrives as an alarm event")
    void anAlarmReachesTheRunningApp() throws Exception {
        Path launcher = packagedLauncher("""
                REBOL []
                alarm 'ping [in 5 s] %ping.reb
                print "set"
                heard: none
                system/ports/event/awake: func [event] [heard: event true]
                wait [system/ports/event 90]
                print ["heard" heard/type heard/data]
                quit
                """, Map.of("ping.reb", """
                REBOL []
                print "ping ran"
                """));

        app = start(launcher);

        assertThat(app.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).isTrue();
        String said = new String(app.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(said).contains("set", "ping ran", "heard alarm ping");
        assertThat(USER_UNITS.resolve("jebol-" + TheExampleApp.IDENTITY + "-ping.timer")).doesNotExist();
    }

    @Test
    @DisplayName("an alarm that fires while the app is not running starts it with no window, runs the alarm's script, and ends")
    void anAlarmStartsTheAppThatIsNotRunning() throws Exception {
        Path launcher = packagedLauncher("""
                REBOL []
                alarm 'note [in 5 s] %note.reb
                print "set"
                quit
                """, Map.of("note.reb", """
                REBOL []
                write %fired.txt "note ran"
                quit
                """));
        Path store = theAppsStore();
        Path written = store.resolve("fired.txt");
        Files.createDirectories(store);
        Files.deleteIfExists(written);

        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            app = start(launcher);
            assertThat(app.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).isTrue();

            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written) || Files.size(written) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the alarm's script wrote nothing within " + PATIENCE_SECONDS + " seconds")
                        .isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        assertThat(written).hasContent("note ran");
        Files.delete(written);
    }
}
