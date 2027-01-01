package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
class TheJebolCommandIsInstalledByPackageManagersEndToEndTest {

    private static final String JAVA_HOME = System.getProperty("java.home");
    private static final int JAVA_OF_THE_BUILD = Runtime.version().feature();
    private static final String RELEASE = "3.22.5.9";

    private record Ended(int status, String said) {
    }

    @TempDir
    Path directory;

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Homebrew is for macOS and Linux, and starts the command with a shell script")
    @DisplayName("Homebrew's archive holds a jebol that runs a script and the dev tools, and its formula names that archive and Java")
    void isInstalledByHomebrew() throws Exception {
        Path made = packageFor("brew", Map.of()).resolve("brew");
        Path archive = made.resolve("downloads/jebol-" + RELEASE + ".tar.gz");
        assertThat(run(Map.of(), "tar", "-xzf", archive.toString(), "-C", directory.toString()).status()).isZero();
        String jebol = directory.resolve("jebol-" + RELEASE + "/jebol").toString();
        Files.writeString(directory.resolve("sum.reb"), "REBOL [] print 20 + 22 quit/return 3");

        Ended script = run(Map.of(), jebol, "sum.reb");
        Ended written = run(Map.of(), jebol, "new", "my-app", "--linux");
        Ended tested = run(Map.of(), jebol, "test", "my-app");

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
    @DisplayName("APT's package is jebol, needs the whole JDK the dev tools package apps with, and adds no app to the menu")
    void isInstalledByApt() throws Exception {
        Path keys = Files.createDirectory(directory.resolve("keys"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        Map<String, String> signing = Map.of("GNUPGHOME", keys.toString(), "JEBOL_APT_KEY", "dev@example.com");
        assertThat(run(signing, "gpg", "--batch", "--passphrase", "", "--quick-generate-key",
                "Example Ltd <dev@example.com>", "ed25519", "sign", "never").status()).isZero();
        try {
            String deb = packageFor("apt", signing).resolve("apt/repository/jebol_" + RELEASE + "_all.deb").toString();
            List<String> files = run(Map.of(), "dpkg-deb", "--contents", deb).said().lines().toList();

            assertThat(run(Map.of(), "dpkg-deb", "--field", deb, "Package", "Version", "Depends").said()).isEqualTo("""
                    Package: jebol
                    Version: %s
                    Depends: openjdk-%d-jdk
                    """.formatted(RELEASE, JAVA_OF_THE_BUILD));
            assertThat(files).anyMatch(line -> line.startsWith("-rwxr-xr-x") && line.endsWith(" ./usr/bin/jebol"))
                    .anyMatch(line -> line.endsWith(" ./usr/share/jebol/jebol-devtools.jar"))
                    .anyMatch(line -> line.endsWith(" ./usr/share/jebol/LICENSE"))
                    .noneMatch(line -> line.contains("applications") || line.contains("jebol-app"));
        } finally {
            run(signing, "gpgconf", "--kill", "all");
        }
    }

    private Path packageFor(String manager, Map<String, String> environment) throws IOException, InterruptedException {
        Path packages = directory.resolve("packages");
        Ended made = run(environment, Path.of(JAVA_HOME, "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), JebolPackages.class.getName(), manager,
                System.getProperty("jebol.commandDeclaration"), System.getProperty("jebol.commandFolder"), RELEASE,
                packages.toString());
        assertThat(made.status()).as(made.said()).isZero();
        return packages;
    }

    private Ended run(Map<String, String> environment, String... command) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(Stream.of(command).toList()).directory(directory.toFile())
                .redirectErrorStream(true);
        starting.environment().put("JAVA_HOME", JAVA_HOME);
        starting.environment().putAll(environment);
        Process running = starting.start();
        running.getOutputStream().close();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), said);
    }
}
