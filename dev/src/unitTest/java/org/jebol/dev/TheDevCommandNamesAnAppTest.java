package org.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TheDevCommandNamesAnAppTest {

    @TempDir
    Path directory;

    private DevCommand read(String... arguments) {
        return DevCommand.readFrom(arguments);
    }

    private void write(String name, String contents) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }

    @Test
    @DisplayName("a folder is served with main.reb as its entry, on any free port")
    void servesAFolder() throws IOException {
        write("main.reb", "Rebol []");

        assertThat(read(directory.toString())).isEqualTo(new DevCommand(directory, "main.reb", 0));
    }

    @Test
    @DisplayName("a folder whose app.reb names its entry is served with that one")
    void servesTheEntryItDeclares() throws IOException {
        write("scripts/start.reb", "Rebol []");
        write("app.reb", "entry: %scripts/start.reb");

        assertThat(read(directory.toString())).isEqualTo(new DevCommand(directory, "scripts/start.reb", 0));
    }

    @Test
    @DisplayName("a script is served from the folder it is in")
    void servesAScript() throws IOException {
        write("tools/draw.reb", "Rebol []");

        assertThat(read("--port", "4400", directory.resolve("tools/draw.reb").toString()))
                .isEqualTo(new DevCommand(directory.resolve("tools"), "draw.reb", 4400));
    }

    @Test
    @DisplayName("a folder with no entry, and a script that is not there, are refused by name")
    void refusesWhatIsNotThere() throws IOException {
        write("notes.txt", "notes");

        assertThatThrownBy(() -> read(directory.toString()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("main.reb");
        assertThatThrownBy(() -> read(directory.resolve("gone.reb").toString()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("gone.reb");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "65536", "many"})
    @DisplayName("a port that is not one is refused")
    void refusesAPort(String port) {
        assertThatThrownBy(() -> read("--port", port, directory.toString()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(port + " is not a port");
    }

    @Test
    @DisplayName("nothing to serve, two things to serve and a switch it has not got are told how it is used")
    void saysHowItIsUsed() {
        assertThatThrownBy(this::read).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("one", "two")).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("--watch", "one")).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("one", "--port")).hasMessage(DevCommand.USAGE);
    }
}
