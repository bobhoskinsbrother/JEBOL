package org.jebol.devtools;

import org.jebol.testing.Needs;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_MAC, requires = Needs.NO_WINDOW_SERVER,
        because = "a process outside the signed-in session has no window server only on macOS")
class APackagedAppRunsWithNoWindowServerEndToEndTest {

    private static final long PATIENCE_SECONDS = 120;

    @TempDir
    Path scratch;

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

        Process app = new ProcessBuilder(launcher.toString()).redirectErrorStream(true).start();

        assertThat(app.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).isTrue();
        String said = new String(app.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(said).doesNotContain("WindowServer is not available");
        assertThat(app.exitValue()).as(said).isZero();
        assertThat(written).hasContent("ran with no window server");
        Files.delete(written);
    }
}
