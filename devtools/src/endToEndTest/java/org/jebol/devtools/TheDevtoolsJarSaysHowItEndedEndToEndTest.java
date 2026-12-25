package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheDevtoolsJarSaysHowItEndedEndToEndTest {

    @TempDir
    Path scratch;

    private int runWithStatusIn(Path status, String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(TheDevtoolsJar.aloneIn(scratch.resolve("jar")).commandFor(arguments));
        command.add(1, "-Djebol.status=" + status);
        return new ProcessBuilder(command).directory(scratch.toFile())
                .redirectErrorStream(true).redirectOutput(scratch.resolve("said.txt").toFile()).start().waitFor();
    }

    @Test
    @DisplayName("a command that did what it was told writes 0 in the file it was given")
    void successIsZero() throws Exception {
        Path status = scratch.resolve("status.txt");

        assertThat(runWithStatusIn(status, "new", "notes", "--linux")).isZero();

        assertThat(status).hasContent("0");
    }

    @Test
    @DisplayName("a command that was refused writes the status it ends with, and leaves nothing beside the file")
    void refusalIsItsStatus() throws Exception {
        Path status = Files.createDirectories(scratch.resolve("kept")).resolve("status.txt");

        assertThat(runWithStatusIn(status, "run", ".")).isEqualTo(1);

        assertThat(status).hasContent("1");
        assertThat(status.getParent().toFile().list()).containsExactly("status.txt");
    }
}
