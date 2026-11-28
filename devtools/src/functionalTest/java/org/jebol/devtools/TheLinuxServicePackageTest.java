package org.jebol.devtools;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "jpackage builds a .deb only on Linux")
class TheLinuxServicePackageTest {

    @TempDir
    static Path directory;

    private static Path deb;

    @BeforeAll
    static void packageTheService() throws IOException {
        AnAppBuild build = AnAppBuild.of(ATestApp.completeIn(directory));
        build.run("packageService");
        try (Stream<Path> found = Files.list(directory.resolve("build/jebol/linux-service/package"))) {
            deb = found.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
    }

    private static String run(String... command) throws IOException, InterruptedException {
        Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + output).isZero();
        return output;
    }

    @Test
    @DisplayName("the service's .deb is named for the identity, apart from the app's own")
    void namedApartFromTheApp() {
        assertThat(deb.getFileName().toString()).isEqualTo("com.example.notes-service_1.2.3_amd64.deb");
    }

    @Test
    @DisplayName("its launcher starts JEBOL as a packaged service, with no window")
    void startsAsAService() throws Exception {
        Path unpacked = directory.resolve("unpacked");
        run("dpkg-deb", "-x", deb.toString(), unpacked.toString());

        String launcherSettings;
        try (Stream<Path> found = Files.walk(unpacked)) {
            launcherSettings = Files.readString(found
                    .filter(path -> path.toString().endsWith(".cfg") && path.getParent().endsWith("app"))
                    .findFirst().orElseThrow());
        }
        assertThat(launcherSettings)
                .contains("java-options=-Djebol.packaged=com.example.notes")
                .contains("java-options=-Djebol.service=true");
    }

    @Test
    @DisplayName("installing it registers its launcher as a systemd service that starts with the machine")
    void installsAsASystemdService() throws Exception {
        String contents = run("dpkg-deb", "-c", deb.toString());
        Path control = directory.resolve("control");
        run("dpkg-deb", "-e", deb.toString(), control.toString());

        assertThat(contents).containsPattern("\\.service");
        assertThat(control.resolve("postinst")).content().contains("systemctl");
    }
}
