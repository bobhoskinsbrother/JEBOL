package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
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

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_MAC, because = "an alarm on macOS is a launchd agent")
class AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest {

    private static final long PATIENCE_SECONDS = 150;
    private static final Path AGENTS = Path.of(System.getProperty("user.home"), "Library/LaunchAgents");

    @TempDir
    Path scratch;

    private Process app;

    @AfterEach
    void stopTheAppAndItsAgents() throws Exception {
        if (app != null) {
            app.destroyForcibly();
        }
        try (Stream<Path> agents = Files.list(AGENTS)) {
            for (Path agent : agents.filter(path -> path.getFileName().toString()
                    .startsWith("jebol." + TheExampleApp.IDENTITY + ".")).toList()) {
                new ProcessBuilder("launchctl", "unload", agent.toString())
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
                Files.delete(agent);
            }
        }
    }

    static Path packagedLauncher(Path scratch, String main, Map<String, String> scripts)
            throws IOException {
        TheExampleApp example = TheExampleApp.copiedInto(scratch);
        Files.writeString(example.directory().resolve("main.reb"), main);
        for (Map.Entry<String, String> script : scripts.entrySet()) {
            Files.writeString(example.directory().resolve(script.getKey()), script.getValue());
        }
        example.run("packageMac");
        return example.directory().resolve("build/jebol/macos/package/" + TheExampleApp.TITLE
                + ".app/Contents/MacOS/" + TheExampleApp.TITLE);
    }

    static Path theAppsStore() {
        return Path.of(System.getProperty("user.home"), "Library/Application Support", TheExampleApp.IDENTITY);
    }

    private Process start(Path launcher) throws IOException {
        return new ProcessBuilder(launcher.toString()).redirectErrorStream(true).start();
    }

    @Test
    @DisplayName("an alarm the running app sets fires through a launchd agent, runs its script in the app, and arrives as an alarm event")
    void anAlarmReachesTheRunningApp() throws Exception {
        Path launcher = packagedLauncher(scratch, """
                REBOL []
                alarm 'ping [in 5 s] %ping.reb
                print "set"
                heard: none
                system/ports/event/awake: func [event] [heard: event true]
                wait [system/ports/event 120]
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
        assertThat(AGENTS.resolve("jebol." + TheExampleApp.IDENTITY + ".ping.plist")).doesNotExist();
    }

    @Test
    @DisplayName("an alarm that fires while the app is not running starts it with no window, runs the alarm's script, and ends")
    void anAlarmStartsTheAppThatIsNotRunning() throws Exception {
        Path launcher = packagedLauncher(scratch, """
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
        assertThat(AGENTS.resolve("jebol." + TheExampleApp.IDENTITY + ".note.plist")).doesNotExist();
        Files.delete(written);
    }
}
