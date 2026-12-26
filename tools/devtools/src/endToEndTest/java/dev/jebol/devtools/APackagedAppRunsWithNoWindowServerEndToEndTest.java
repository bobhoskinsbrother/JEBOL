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

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_MAC,
        because = "a process outside the signed-in session has no window server only on macOS")
class APackagedAppRunsWithNoWindowServerEndToEndTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final String AGENT = "jebol." + TheExampleApp.IDENTITY + ".no-window-server";
    private static final String SESSION_WITH_NO_WINDOW_SERVER = "Background";
    private static final String RUN_AND_SAY_HOW_IT_ENDED = """
            #!/bin/bash
            launchctl managername > session
            "$1" > said 2>&1
            echo $? > ending
            mv ending ended
            """;
    private static final String AGENT_THAT_RUNS_IT = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>Label</key><string>%s</string>
                <key>ProgramArguments</key>
                <array><string>/bin/bash</string><string>%s</string><string>%s</string></array>
                <key>WorkingDirectory</key><string>%s</string>
                <key>LimitLoadToSessionType</key><string>Background</string>
                <key>RunAtLoad</key><true/>
            </dict>
            </plist>
            """;

    @TempDir
    Path scratch;

    @AfterEach
    void removeAgent() throws Exception {
        launchctl("bootout", usersDomain() + "/" + AGENT);
    }

    @Test
    @DisplayName("with no window server, as a launchd daemon has none, the packaged app runs its script headless rather than dying at boot")
    void runsHeadlessWithNoWindowServer() throws Exception {
        Path launcher = AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.packagedLauncher(scratch, """
                REBOL []
                write %no-window-server.txt "ran with no window server"
                quit
                """, Map.of());
        Path written = AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.theAppsStore()
                .resolve("no-window-server.txt");
        Files.deleteIfExists(written);

        Path ran = runOutsideTheSignedInSession(launcher);

        assertThat(ran.resolve("session")).hasContent(SESSION_WITH_NO_WINDOW_SERVER);
        String said = Files.readString(ran.resolve("said"));
        assertThat(said).doesNotContain("WindowServer is not available");
        assertThat(ran.resolve("ended")).as(said).hasContent("0");
        assertThat(written).hasContent("ran with no window server");
        Files.delete(written);
    }

    private Path runOutsideTheSignedInSession(Path launcher) throws IOException, InterruptedException {
        Path folder = Files.createDirectory(scratch.resolve("outside"));
        Path runner = Files.writeString(folder.resolve("run.sh"), RUN_AND_SAY_HOW_IT_ENDED);
        Path agent = Files.writeString(folder.resolve("agent.plist"),
                AGENT_THAT_RUNS_IT.formatted(AGENT, runner, launcher, folder));
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            folder.register(watching, StandardWatchEventKinds.ENTRY_CREATE);
            assertThat(launchctl("bootstrap", usersDomain(), agent.toString())).isEmpty();
            long givenUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(folder.resolve("ended"))) {
                WatchKey changed = watching.poll(givenUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the app had not ended after " + PATIENCE_SECONDS + " seconds").isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        return folder;
    }

    private static String usersDomain() throws IOException {
        return "user/" + Files.getAttribute(Path.of(System.getProperty("user.home")), "unix:uid");
    }

    private static String launchctl(String... arguments) throws IOException, InterruptedException {
        String[] command = new String[arguments.length + 1];
        command[0] = "launchctl";
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        running.waitFor();
        return said.strip();
    }
}
