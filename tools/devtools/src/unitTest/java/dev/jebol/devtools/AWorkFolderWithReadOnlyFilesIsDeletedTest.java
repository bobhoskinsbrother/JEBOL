package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AWorkFolderWithReadOnlyFilesIsDeletedTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("a file that may only be read is deleted with its folder, as jpackage makes a Windows program one")
    void deletesReadOnlyFiles() throws IOException {
        Path folder = Files.createDirectories(directory.resolve("package/notes"));
        Path program = Files.writeString(folder.resolve("notes.exe"), "a program");
        assertThat(program.toFile().setReadOnly()).isTrue();

        AppFiles.deleteRecursively(directory.resolve("package"));

        assertThat(directory.resolve("package")).doesNotExist();
    }
}
