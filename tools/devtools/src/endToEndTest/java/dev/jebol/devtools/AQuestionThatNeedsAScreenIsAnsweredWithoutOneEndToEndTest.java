package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@RunsOn(value = DESKTOP_LINUX, because = "only X11 names a display by an address that nothing may answer at")
class AQuestionThatNeedsAScreenIsAnsweredWithoutOneEndToEndTest {

    private static final int SECONDS_BEFORE_IT_COUNTS_AS_HUNG = 30;

    @TempDir
    Path scratch;

    private ProcessBuilder describeLayout() throws IOException {
        ProcessBuilder asking = new ProcessBuilder(
                TheDevtoolsJar.aloneIn(scratch.resolve("jar")).commandFor("describe-dialect", "layout"))
                .directory(scratch.toFile()).redirectErrorStream(true).redirectOutput(said().toFile());
        Map<String, String> environment = asking.environment();
        environment.keySet().removeAll(List.of("DISPLAY", "WAYLAND_DISPLAY"));
        environment.put("HOME", scratch.toString());
        environment.put("XDG_DATA_HOME", scratch.resolve("data").toString());
        return asking;
    }

    private Path said() {
        return scratch.resolve("said.txt");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DISPLAY", "WAYLAND_DISPLAY"})
    @DisplayName("describe-dialect layout, over SSH where a display is named and none answers, says so and ends")
    void saysThatNoDisplayAnswers(String named) throws Exception {
        ProcessBuilder asking = describeLayout();
        asking.environment().put(named, ":7777");

        Process running = asking.start();
        boolean ended = running.waitFor(SECONDS_BEFORE_IT_COUNTS_AS_HUNG, TimeUnit.SECONDS);
        running.descendants().forEach(ProcessHandle::destroy);
        running.destroy();

        assertThat(ended).as(Files.readString(said(), StandardCharsets.UTF_8)).isTrue();
        assertThat(running.exitValue()).isNotZero();
        assertThat(said()).content().contains("no window can be shown", "DISPLAY").doesNotContain("\tat ");
    }
}
