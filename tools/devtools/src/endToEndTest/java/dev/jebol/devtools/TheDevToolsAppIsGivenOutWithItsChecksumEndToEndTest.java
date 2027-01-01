package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TheDevToolsAppIsGivenOutWithItsChecksumEndToEndTest {

    private static final String OF_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @TempDir
    Path directory;

    private Path packages;
    private Path downloads;

    @BeforeEach
    void makeFolders() throws IOException {
        packages = Files.createDirectories(directory.resolve("packages"));
        downloads = directory.resolve("release");
    }

    private void make(String... names) throws IOException {
        for (String name : names) {
            Files.writeString(packages.resolve(name), "abc");
        }
    }

    private List<String> giveOutFor(Platform platform, String processor) {
        return new DevtoolsDownloads(packages, downloads, platform, processor).gather().stream()
                .map(each -> each.getFileName().toString()).toList();
    }

    private List<String> listDownloads() throws IOException {
        try (Stream<Path> there = Files.list(downloads)) {
            return there.map(each -> each.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    @DisplayName("Ubuntu's is the .deb, named for no version, with its checksum as sha256sum reads it")
    void givesOutUbuntus() throws IOException {
        make("dev.jebol.devtools_3.22.5.1_amd64.deb");

        assertThat(giveOutFor(Platform.LINUX, "x64")).containsExactly("jebol-devtools-ubuntu-x64.deb");

        assertThat(downloads.resolve("jebol-devtools-ubuntu-x64.deb")).hasContent("abc");
        assertThat(Files.readString(downloads.resolve("jebol-devtools-ubuntu-x64.deb.sha256")))
                .isEqualTo(OF_ABC + "  jebol-devtools-ubuntu-x64.deb\n");
    }

    @Test
    @DisplayName("Windows has two, the app's folder zipped and the setup program")
    void givesOutWindowss() throws IOException {
        make("JEBOL Devtools-3.22.5.1.zip", "JEBOL Devtools-3.22.5.1.exe");
        Files.createDirectories(packages.resolve("JEBOL Devtools"));

        giveOutFor(Platform.WINDOWS, "x64");

        assertThat(listDownloads()).containsExactly(
                "jebol-devtools-windows-x64-setup.exe", "jebol-devtools-windows-x64-setup.exe.sha256",
                "jebol-devtools-windows-x64.zip", "jebol-devtools-windows-x64.zip.sha256");
    }

    @Test
    @DisplayName("one given out before is replaced, and its checksum with it")
    void replacesTheOneBefore() throws IOException {
        Files.createDirectories(downloads);
        Files.writeString(downloads.resolve("jebol-devtools-ubuntu-x64.deb"), "older and longer");
        Files.writeString(downloads.resolve("jebol-devtools-ubuntu-x64.deb.sha256"), "older");
        make("app.deb");

        giveOutFor(Platform.LINUX, "x64");

        assertThat(downloads.resolve("jebol-devtools-ubuntu-x64.deb")).hasContent("abc");
        assertThat(downloads.resolve("jebol-devtools-ubuntu-x64.deb.sha256")).content().startsWith(OF_ABC);
    }

    @ParameterizedTest(name = "{0} with {1} says {2}")
    @CsvSource({
            "LINUX, none, ends with .deb",
            "LINUX, a.deb b.deb, has 2",
            "WINDOWS, a.zip, ends with .exe",
            "WINDOWS, a.exe, ends with .zip",
            "MACOS, a.zip, ends with .app"})
    @DisplayName("a package that is missing, or there twice, is refused by its kind")
    void refusesWhatIsNotThere(Platform platform, String made, String why) throws IOException {
        make(made.split(" "));

        assertThatThrownBy(() -> giveOutFor(platform, "x64")).isInstanceOf(PackagingRefused.class)
                .hasMessageContaining(why);
    }

    @ParameterizedTest
    @CsvSource({"aarch64, arm64", "amd64, x64", "x86_64, x64"})
    @DisplayName("the processor has the name people look for")
    void namesProcessors(String javas, String named) {
        assertThat(DevtoolsDownloads.nameProcessor(javas)).isEqualTo(named);
    }

    @Test
    @RunsOn(value = DESKTOP_MAC, because = "ditto, which zips an app with its links and permissions, is macOS's")
    @DisplayName("a Mac's is the .app zipped, whose links and programs are as they were once it is unpacked")
    void givesOutAMacs() throws IOException {
        Path inside = Files.createDirectories(packages.resolve("JEBOL Devtools.app/Contents/MacOS"));
        Path program = Files.writeString(inside.resolve("JEBOL Devtools"), "abc");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        Files.createSymbolicLink(inside.resolve("linked"), Path.of("JEBOL Devtools"));

        assertThat(giveOutFor(Platform.MACOS, "arm64")).containsExactly("jebol-devtools-mac-arm64.zip");

        Path unpacked = Files.createDirectories(directory.resolve("unpacked"));
        new OwnPrograms().run(List.of("ditto", "-x", "-k", downloads.resolve("jebol-devtools-mac-arm64.zip").toString(),
                unpacked.toString()), directory, Map.of());
        Path again = unpacked.resolve("JEBOL Devtools.app/Contents/MacOS");
        assertThat(again.resolve("JEBOL Devtools")).isExecutable();
        assertThat(again.resolve("linked")).isSymbolicLink();
        assertThat(downloads.resolve("jebol-devtools-mac-arm64.zip.sha256")).exists();
    }
}
