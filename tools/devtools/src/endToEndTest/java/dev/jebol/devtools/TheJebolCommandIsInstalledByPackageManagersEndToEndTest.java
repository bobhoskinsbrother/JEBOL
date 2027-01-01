package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
class TheJebolCommandIsInstalledByPackageManagersEndToEndTest {

    private static final int JAVA_OF_THE_BUILD = Runtime.version().feature();
    private static final String RELEASE = "3.22.5.9";

    @TempDir
    Path directory;

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Homebrew is for macOS and Linux, and starts the command with a shell script")
    @DisplayName("Homebrew's archive holds a jebol that runs a script and the dev tools, and its formula names that archive and Java")
    void isInstalledByHomebrew() throws Exception {
        Path made = new JebolPackaged(directory).forHomebrew(RELEASE);
        Path archive = made.resolve("downloads/jebol-" + RELEASE + ".tar.gz");
        assertThat(run("tar", "-xzf", archive.toString(), "-C", directory.toString()).status()).isZero();
        String jebol = directory.resolve("jebol-" + RELEASE + "/jebol").toString();
        Files.writeString(directory.resolve("sum.reb"), "REBOL [] print 20 + 22 quit/return 3");

        EndedProgram script = run(jebol, "sum.reb");
        EndedProgram written = run(jebol, "new", "my-app", "--linux");
        EndedProgram tested = run(jebol, "test", "my-app");

        assertThat(script.said()).contains("42");
        assertThat(script.status()).isEqualTo(3);
        assertThat(written.status()).as(written.said()).isZero();
        assertThat(tested.status()).as(tested.said()).isZero();
        assertThat(Files.readString(made.resolve("tap/Formula/jebol.rb")))
                .startsWith("class Jebol < Formula\n")
                .contains("https://github.com/bobhoskinsbrother/JEBOL/releases/download/" + RELEASE + "/" + archive.getFileName(),
                        Checksum.sha256(archive), "openjdk@" + JAVA_OF_THE_BUILD, "Apache-2.0");
    }

    @Test
    @RunsOn(value = DESKTOP_LINUX, because = "dpkg and the key APT checks with are Linux's")
    @DisplayName("APT's package is jebol, needs the whole JDK and the fakeroot that apps are packaged with, and adds no app to the menu")
    void isInstalledByApt() throws Exception {
        JebolPackaged packaged = new JebolPackaged(directory);
        packaged.makeSigningKey();
        try {
            String deb = packaged.forApt(RELEASE).resolve("jebol_" + RELEASE + "_all.deb").toString();
            List<String> files = run("dpkg-deb", "--contents", deb).said().lines().toList();

            assertThat(run("dpkg-deb", "--field", deb, "Package", "Version", "Depends").said()).isEqualTo("""
                    Package: jebol
                    Version: %s
                    Depends: openjdk-%d-jdk, fakeroot
                    """.formatted(RELEASE, JAVA_OF_THE_BUILD));
            assertThat(files).anyMatch(line -> line.startsWith("-rwxr-xr-x") && line.endsWith(" ./usr/bin/jebol"))
                    .anyMatch(line -> line.endsWith(" ./usr/share/jebol/jebol-devtools.jar"))
                    .anyMatch(line -> line.endsWith(" ./usr/share/jebol/LICENSE"))
                    .noneMatch(line -> line.contains("applications") || line.contains("jebol-app"));
        } finally {
            packaged.stopKeyAgent();
        }
    }

    private EndedProgram run(String... command) throws IOException, InterruptedException {
        return EndedProgram.run(directory, Map.of(), command);
    }
}
