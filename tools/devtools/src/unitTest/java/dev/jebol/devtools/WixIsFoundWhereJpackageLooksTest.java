package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WixIsFoundWhereJpackageLooksTest {

    @TempDir
    Path computer;

    private final Map<String, String> environment = new HashMap<>();

    private Path put(String folder, String... programs) throws IOException {
        Path made = Files.createDirectories(computer.resolve(folder));
        for (String program : programs) {
            Files.createFile(made.resolve(program));
        }
        return made;
    }

    private boolean isFound() {
        return WixToolset.isInstalled(environment::get);
    }

    @Test
    @DisplayName("a computer without WiX, or with no environment to say where to look, has none")
    void isNotFoundWhereItIsNot() throws IOException {
        assertThat(isFound()).isFalse();

        environment.put("PATH", put("bin", "git.exe") + File.pathSeparator + computer.resolve("gone"));
        environment.put("USERPROFILE", put("me").toString());
        environment.put("ProgramFiles", put("Programs/Other").getParent().toString());

        assertThat(isFound()).isFalse();
    }

    @Test
    @DisplayName("wix.exe is found in any folder of the PATH")
    void isFoundOnThePath() throws IOException {
        environment.put("PATH", put("first") + File.pathSeparator + put("second", "wix.exe"));

        assertThat(isFound()).isTrue();
    }

    @Test
    @DisplayName("wix.exe is found where .NET puts a person's tools")
    void isFoundAmongTheDotnetTools() throws IOException {
        put("me/.dotnet/tools", "wix.exe");
        environment.put("USERPROFILE", computer.resolve("me").toString());

        assertThat(isFound()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ProgramFiles", "ProgramFiles(x86)"})
    @DisplayName("WiX 3 is found in the folder its installer makes, when both its compiler and its linker are there")
    void isFoundAsWixThree(String programFiles) throws IOException {
        Path bin = put("Programs/WiX Toolset v3.14/bin", "candle.exe");
        environment.put(programFiles, computer.resolve("Programs").toString());
        assertThat(isFound()).isFalse();

        Files.createFile(bin.resolve("light.exe"));

        assertThat(isFound()).isTrue();
    }

    @Test
    @DisplayName("a folder of the PATH that is no path at all is passed over")
    void passesOverWhatIsNoPath() throws IOException {
        environment.put("PATH", "\0bad" + File.pathSeparator + File.pathSeparator + put("good", "wix.exe"));

        assertThat(isFound()).isTrue();
    }
}
