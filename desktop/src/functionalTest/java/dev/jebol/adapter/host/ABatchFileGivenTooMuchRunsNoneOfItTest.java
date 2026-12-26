package dev.jebol.adapter.host;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;

@RunsOn(value = DESKTOP_WINDOWS, because = "only cmd.exe runs a batch file")
class ABatchFileGivenTooMuchRunsNoneOfItTest {

    private static final String LINE_OF_BATCH_FILE = """
            @echo "%s" %%* end>heard.txt
            """.formatted("p".repeat(250));

    @TempDir
    Path folder;

    @ParameterizedTest(name = "{0} characters before the first command")
    @ValueSource(ints = {10, 6500, 6700, 6900, 7050, 9000})
    @DisplayName("an argument that makes the line longer than cmd.exe reads is refused, and nothing in it is run")
    void runsNothingInTheArgument(int before) throws IOException, InterruptedException {
        Path batch = Files.writeString(folder.resolve("run.cmd"), LINE_OF_BATCH_FILE);
        String argument = "x".repeat(before) + "&echo hit>made.txt&".repeat(50);

        Process process = new ProcessBuilder(
                ShellCommands.asShellCommand(List.of(batch.toString(), argument), false, true))
                .directory(folder.toFile())
                .redirectErrorStream(true)
                .start();
        process.getInputStream().readAllBytes();
        process.waitFor();

        assertThat(folder.resolve("made.txt")).doesNotExist();
        assertThat(Files.exists(folder.resolve("heard.txt"))).isEqualTo(process.exitValue() == 0);
    }
}
