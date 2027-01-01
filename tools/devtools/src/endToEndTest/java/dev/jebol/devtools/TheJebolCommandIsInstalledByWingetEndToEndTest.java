package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@RunsOn(value = DESKTOP_WINDOWS, because = "WinGet installs a Windows program, which is compiled and packed there alone")
class TheJebolCommandIsInstalledByWingetEndToEndTest {

    private static final String COMMAND = "jebol-under-test";
    private static final Path INSTALLED = Path.of(String.valueOf(System.getenv("LOCALAPPDATA")), "Programs", COMMAND);
    private static final String FIRST = "3.22.5.8";
    private static final String SECOND = "3.22.5.9";

    private record Ended(int status, String said) {
    }

    @TempDir
    static Path directory;

    private static Path first;
    private static Path second;

    @BeforeAll
    static void packageTwoReleases() throws Exception {
        Path declared = Files.createDirectory(directory.resolve("declared"));
        Path jebols = Path.of(System.getProperty("jebol.commandDeclaration"));
        Files.copy(jebols.resolve("icon.png"), declared.resolve("icon.png"));
        String declaration = Files.readString(jebols.resolve("app.reb"));
        String renamed = declaration.replaceFirst("(?m)^command:.*$", "command: " + COMMAND)
                .replaceFirst("(?m)^id:.*$", "id: dev.jebol.command.test");
        assertThat(renamed).isNotEqualTo(declaration);
        Files.writeString(declared.resolve("app.reb"), renamed);
        first = packageRelease(declared, FIRST);
        second = packageRelease(declared, SECOND);
    }

    @AfterAll
    static void removeWhatIsLeft() throws Exception {
        for (Path each : Stream.of(second, first).filter(Objects::nonNull).toList()) {
            run(directory, "msiexec", "/x", installerIn(each).toString(), "/qn", "/norestart");
        }
    }

    private static Path packageRelease(Path declared, String release) throws Exception {
        Path packages = directory.resolve(release);
        Ended made = run(directory, Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), JebolPackages.class.getName(), "winget", declared.toString(),
                System.getProperty("jebol.commandFolder"), release, packages.toString());
        assertThat(made.status()).as(made.said()).isZero();
        return packages.resolve("winget/package");
    }

    private static Path installerIn(Path packages) throws IOException {
        try (Stream<Path> made = Files.list(packages)) {
            return made.filter(each -> each.toString().endsWith(".msi")).findFirst().orElseThrow();
        }
    }

    private static ProcessBuilder describe(Path in, String... command) {
        ProcessBuilder starting = new ProcessBuilder(command).redirectErrorStream(true).directory(in.toFile());
        starting.environment().remove("JAVA_HOME");
        return starting;
    }

    private static Ended run(Path in, String... command) throws IOException, InterruptedException {
        Process running = describe(in, command).start();
        running.getOutputStream().close();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), said);
    }

    private static String jebol() {
        return INSTALLED.resolve(COMMAND + ".exe").toString();
    }

    private static Ended install(Path packages) throws Exception {
        return run(directory, "msiexec", "/i", installerIn(packages).toString(), "/qn", "/norestart");
    }

    private static List<String> usersPath() throws Exception {
        String value = run(directory, "powershell", "-NoProfile", "-Command",
                "[Environment]::GetEnvironmentVariable('Path', 'User')").said().strip();
        return Stream.of(value.split(";")).map(each -> each.replaceAll("\\\\$", "")).toList();
    }

    @Test
    @Order(1)
    @DisplayName("the manifest names the installer, its checksum and the JDK that WinGet installs for it")
    void theManifestNamesItsJava() throws Exception {
        Path installer = installerIn(first);

        assertThat(Files.readAllLines(first.resolve("manifests/j/JEBOL/JEBOL/" + FIRST + "/JEBOL.JEBOL.installer.yaml")))
                .contains("  - PackageIdentifier: " + '"' + "EclipseAdoptium.Temurin." + JavaRequired.VERSION + ".JDK" + '"',
                        "  InstallerSha256: " + Checksum.sha256(installer).toUpperCase(Locale.ROOT));
    }

    @Test
    @Order(2)
    @DisplayName("installed, its folder is on the user's path, with JEBOL, the dev tools and the licence, and no Java")
    void isInstalledWithoutAJava() throws Exception {
        assertThat(install(first).status()).isZero();

        assertThat(usersPath()).containsOnlyOnce(INSTALLED.toString());
        assertThat(INSTALLED.resolve("app")).isDirectoryContaining("glob:**/jebol.jar")
                .isDirectoryContaining("glob:**/jebol-devtools.jar").isDirectoryContaining("glob:**/LICENSE");
        try (Stream<Path> files = Files.walk(INSTALLED)) {
            assertThat(files.map(each -> each.getFileName().toString())).doesNotContain("java.dll", "jvm.dll", "runtime");
        }
    }

    @Test
    @Order(3)
    @DisplayName("with no JAVA_HOME it runs a script with Temurin's Java, hears its input, and ends with the script's status")
    void runsAScript() throws Exception {
        Files.writeString(directory.resolve("sum.reb"), """
                REBOL []
                print ["heard" mold system/options/args input]
                quit/return 3
                """);
        Process running = describe(directory, jebol(), "sum.reb", "two words").start();
        running.outputWriter(StandardCharsets.UTF_8).append("typed here\n").close();

        assertThat(new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8)).contains("""
                heard ["two words"] typed here""");
        assertThat(running.waitFor()).isEqualTo(3);
    }

    @Test
    @Order(4)
    @DisplayName("it writes an app, and the app's test passes")
    void writesAndTestsAnApp() throws Exception {
        Ended written = run(directory, jebol(), "new", "my-app", "--windows");
        Ended tested = run(directory, jebol(), "test", "my-app");

        assertThat(written.status()).as(written.said()).isZero();
        assertThat(tested.status()).as(tested.said()).isZero();
    }

    @Test
    @Order(5)
    @DisplayName("ended by another program, it leaves no Java running")
    void leavesNoJavaRunning() throws Exception {
        Files.writeString(directory.resolve("wait.reb"), """
                REBOL []
                print "waiting"
                wait 0:02
                """);
        Process running = describe(directory, jebol(), "wait.reb").start();
        BufferedReader said = running.inputReader(StandardCharsets.UTF_8);
        assertThat(said.readLine()).isEqualTo("waiting");
        List<ProcessHandle> started = running.toHandle().children().toList();
        CompletableFuture<?> ended = CompletableFuture.allOf(started.stream().map(ProcessHandle::onExit)
                .toArray(CompletableFuture[]::new));

        assertThat(started).isNotEmpty();
        running.destroyForcibly();

        ended.get(20, TimeUnit.SECONDS);
    }

    @Test
    @Order(6)
    @DisplayName("upgraded to a release whose fourth number alone is higher, it is the new one, on the path once")
    void isUpgraded() throws Exception {
        assertThat(install(second).status()).isZero();

        assertThat(usersPath()).containsOnlyOnce(INSTALLED.toString());
        assertThat(run(directory, "powershell", "-NoProfile", "-Command",
                "(Get-Item '" + jebol() + "').VersionInfo.FileVersion").said().strip()).isEqualTo(SECOND);
        assertThat(run(directory, jebol(), "sum.reb").status()).isEqualTo(3);
    }

    @Test
    @Order(7)
    @DisplayName("removed, its folder is gone from the disk and the path")
    void leavesWindowsAsItWas() throws Exception {
        assertThat(run(directory, "msiexec", "/x", installerIn(second).toString(), "/qn", "/norestart").status()).isZero();

        assertThat(usersPath()).doesNotContain(INSTALLED.toString());
        assertThat(INSTALLED).doesNotExist();
    }
}
