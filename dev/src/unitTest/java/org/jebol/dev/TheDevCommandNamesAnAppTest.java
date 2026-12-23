package org.jebol.dev;

import org.jebol.adapter.cli.JebolCommandLine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TheDevCommandNamesAnAppTest {

    @TempDir
    Path directory;

    private DevCommand read(String... arguments) {
        return DevCommand.readFrom(List.of(arguments));
    }

    private void write(String name, String contents) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }

    @Test
    @DisplayName("a folder is served with main.reb as its entry, on any free port, and the app is run")
    void servesAFolder() throws IOException {
        write("main.reb", "Rebol []");

        DevCommand command = read(directory.toString());

        assertThat(command.folder()).isEqualTo(directory);
        assertThat(command.findEntry()).isEqualTo("main.reb");
        assertThat(command.appFolder()).contains(directory);
        assertThat(command.port()).isZero();
        assertThat(command.servesAlone()).isFalse();
    }

    @Test
    @DisplayName("a folder whose app.reb names its entry is served with that one, as it is when it is asked for")
    void servesTheEntryItDeclares() throws IOException {
        write("scripts/start.reb", "Rebol []");
        write("scripts/other.reb", "Rebol []");
        write("app.reb", "entry: %scripts/start.reb");
        DevCommand command = read(directory.toString());
        assertThat(command.findEntry()).isEqualTo("scripts/start.reb");

        write("app.reb", "entry: %scripts/other.reb");
        assertThat(command.findEntry()).isEqualTo("scripts/other.reb");
    }

    @Test
    @DisplayName("a script is served from the folder it is in, which is no app of its own")
    void servesAScript() throws IOException {
        write("tools/draw.reb", "Rebol []");

        DevCommand command = read("--port", "4400", "--serve", directory.resolve("tools/draw.reb").toString());

        assertThat(command.folder()).isEqualTo(directory.resolve("tools"));
        assertThat(command.findEntry()).isEqualTo("draw.reb");
        assertThat(command.appFolder()).isEmpty();
        assertThat(command.port()).isEqualTo(4400);
        assertThat(command.servesAlone()).isTrue();
    }

    @Test
    @DisplayName("jebol's own switches and the app's arguments are kept as they were written")
    void keepsWhatIsForJebol() throws IOException {
        write("main.reb", "Rebol []");
        String app = directory.toString();

        assertThat(read("--port", "4400", "--screen=window", "-s", "--import", "json", app, "--port", "80").forJebol())
                .isEqualTo(new JebolCommandLine(
                        List.of("--screen=window", "-s", "--import", "json", app, "--port", "80")));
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
    @DisplayName("nothing to run and a switch neither it nor jebol has are told how it is used")
    void saysHowItIsUsed() {
        assertThatThrownBy(this::read).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("--serve")).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("--watch", "one")).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("--version-of-this", "one")).hasMessage(DevCommand.USAGE);
        assertThatThrownBy(() -> read("-v", "one")).hasMessage(DevCommand.USAGE);
    }
}
