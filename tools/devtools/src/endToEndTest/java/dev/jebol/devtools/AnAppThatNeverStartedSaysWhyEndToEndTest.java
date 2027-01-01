package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAppThatNeverStartedSaysWhyEndToEndTest {

    private static final String NO_SUCH_SCREEN = ":4321";

    @TempDir
    Path scratch;

    @Test
    @RunsOn(value = DESKTOP_LINUX, because = "DISPLAY names a screen on Linux alone, so only there can a test name one that is not there")
    @DisplayName("tests of an app whose screen is not there fail with what Java wrote about the screen")
    void saysWhatJavaWrote() throws Exception {
        TheDevtoolsJar devtools = TheDevtoolsJar.aloneIn(scratch.resolve("jar"));
        devtools.run(scratch, "new", "notes", "--linux");
        ProcessBuilder starting = new ProcessBuilder(devtools.commandFor("test", "notes")).directory(scratch.toFile())
                .redirectErrorStream(true);
        Map<String, String> environment = starting.environment();
        environment.remove("WAYLAND_DISPLAY");
        environment.put("DISPLAY", NO_SUCH_SCREEN);

        Process testing = starting.start();
        String said = new String(testing.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(testing.waitFor()).isEqualTo(1);
        assertThat(said).contains("the app was not started", "Can't connect to X11 window server using '" + NO_SUCH_SCREEN);
    }
}
