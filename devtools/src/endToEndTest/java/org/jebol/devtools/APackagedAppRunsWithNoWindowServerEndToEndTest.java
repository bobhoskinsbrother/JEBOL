package org.jebol.devtools;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_MAC, because = "a process outside the signed-in session has no window server only on macOS")
class APackagedAppRunsWithNoWindowServerEndToEndTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final String LABEL = "jebol." + TheExampleApp.IDENTITY + ".no-window-server";

    @TempDir
    Path scratch;

    private static String userDomain() throws IOException, InterruptedException {
        Process asking = new ProcessBuilder("id", "-u").start();
        String user = new String(asking.getInputStream().readAllBytes()).strip();
        asking.waitFor();
        return "user/" + user;
    }

    private static int launchctl(List<String> arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("launchctl"));
        command.addAll(arguments);
        return new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
    }

    @AfterEach
    void removeTheJob() throws Exception {
        launchctl(List.of("bootout", userDomain() + "/" + LABEL));
    }

    private Path jobStarting(Path launcher, Path errors) throws IOException {
        Path plist = scratch.resolve(LABEL + ".plist");
        Files.writeString(plist, """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                <key>Label</key><string>%s</string>
                <key>ProgramArguments</key><array><string>%s</string></array>
                <key>RunAtLoad</key><true/>
                <key>StandardErrorPath</key><string>%s</string>
                </dict>
                </plist>
                """.formatted(LABEL, launcher, errors));
        return plist;
    }

    @Test
    @DisplayName("started by launchd outside the signed-in session, as a daemon is, the packaged app runs its script headless rather than dying at boot")
    void runsHeadlessWithNoWindowServer() throws Exception {
        Path launcher = AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.packagedLauncher(scratch, """
                REBOL []
                write %no-window-server.txt "ran with no window server"
                quit
                """, Map.of());
        Path store = AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.theAppsStore();
        Path written = store.resolve("no-window-server.txt");
        Path errors = scratch.resolve("errors.txt");
        Files.createDirectories(store);
        Files.deleteIfExists(written);

        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            assertThat(launchctl(List.of("bootstrap", userDomain(), jobStarting(launcher, errors).toString())))
                    .as("launchctl bootstrap").isZero();

            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written)) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as(() -> "the app wrote nothing within " + PATIENCE_SECONDS
                        + " seconds; it said " + readIfThere(errors)).isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        assertThat(written).hasContent("ran with no window server");
        assertThat(readIfThere(errors)).doesNotContain("WindowServer is not available");
        Files.delete(written);
    }

    private static String readIfThere(Path file) {
        try {
            return Files.exists(file) ? Files.readString(file) : "";
        } catch (IOException unreadable) {
            return unreadable.toString();
        }
    }
}
