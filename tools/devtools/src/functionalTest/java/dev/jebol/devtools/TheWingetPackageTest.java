package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "WinGet installs a Windows program, which jpackage makes there alone")
class TheWingetPackageTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String IDENTITY = "dev.jebol.winget.notes";
    private static final String COMMAND = "jebol-winget-notes";
    private static final String REGISTERED = "HKCU\\Software\\Classes\\AppUserModelId\\" + IDENTITY;
    private static final Path INSTALLED = Path.of(String.valueOf(System.getenv("LOCALAPPDATA")), "Programs", COMMAND);

    private static final String SAYS_WHAT_IT_HEARD = """
            REBOL [title: "Notes"]
            print ["heard" mold system/options/args]
            print read/string join system/options/path %typed.txt
            quit/return 3
            """;

    private record Ended(int status, String output) {
    }

    @TempDir
    static Path directory;

    private static Path first;
    private static Path second;

    @BeforeAll
    static void packageTwoVersions() throws Exception {
        first = packageVersion("1.2.3");
        second = packageVersion("1.2.4");
    }

    @AfterAll
    static void removeWhatIsLeft() throws Exception {
        for (Path each : Stream.of(second, first).filter(made -> made != null).toList()) {
            run(directory, "msiexec", "/x", installerIn(each).toString(), "/qn", "/norestart");
        }
        run(directory, "reg", "delete", REGISTERED, "/f");
    }

    private static Path packageVersion(String version) throws Exception {
        Path app = directory.resolve("app " + version);
        ATestApp.smallestIn(app).withAppReb(ATestApp.SMALLEST_APP_REB.replace("com.example.notes", IDENTITY)
                .replace("1.2.3", version) + """
                files:     machine
                command:   %s
                downloads: https://example.com/notes/v:version/
                licence:   "MIT"
                """.formatted(COMMAND)).withFile("main.reb", SAYS_WHAT_IT_HEARD).withFile(".env", "PASSWORD=secret");
        Ended made = run(directory, JAVA, "-cp", System.getProperty("java.class.path"), DevtoolsCommand.class.getName(),
                "package", "--winget", app.toString());
        assertThat(made.status()).as(made.output()).isZero();
        return app.resolve("build/jebol/winget/package");
    }

    private static Path installerIn(Path packages) throws IOException {
        try (Stream<Path> made = Files.list(packages)) {
            return made.filter(each -> each.toString().endsWith(".msi")).findFirst().orElseThrow();
        }
    }

    private static Ended run(Path in, String... command) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(command).redirectErrorStream(true).directory(in.toFile());
        starting.environment().put("APPDATA", directory.resolve("kept").toString());
        Process running = starting.start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), output);
    }

    private static void install(Path packages) throws Exception {
        Path log = directory.resolve("install.log");
        Ended ended = run(directory, "msiexec", "/i", installerIn(packages).toString(), "/qn", "/norestart", "/log", log.toString());
        assertThat(ended.status()).as("msiexec, whose log is %s",
                Files.exists(log) ? Files.readString(log, StandardCharsets.UTF_16LE) : "not there").isZero();
    }

    private static List<String> usersPath() throws Exception {
        String value = run(directory, "powershell", "-NoProfile", "-Command",
                "[Environment]::GetEnvironmentVariable('Path', 'User')").output().strip();
        return Stream.of(value.split(";")).map(each -> each.replaceAll("\\\\$", "")).toList();
    }

    private static boolean isRegistered() throws Exception {
        return run(directory, "reg", "query", REGISTERED).status() == 0;
    }

    private static Ended type(String... words) throws Exception {
        Path typedIn = Files.createDirectories(directory.resolve("typed in"));
        Files.writeString(typedIn.resolve("typed.txt"), "from the folder it is typed in");
        return run(typedIn, Stream.concat(Stream.of(INSTALLED.resolve(COMMAND + ".exe").toString()), Stream.of(words))
                .toArray(String[]::new));
    }

    @Test
    @Order(1)
    @DisplayName("the three manifests are where Microsoft's repository keeps them, with the installer's address and checksum")
    void theManifestsNameTheInstaller() throws Exception {
        Path folder = first.resolve("manifests/e/ExampleLtd/Notes/1.2.3");
        Path installer = installerIn(first);

        assertThat(installer.getFileName()).hasToString(
                COMMAND + "-1.2.3-" + PackageWinget.architectureOf(System.getProperty("os.arch")) + ".msi");
        assertThat(folder.resolve("ExampleLtd.Notes.yaml")).isRegularFile();
        assertThat(folder.resolve("ExampleLtd.Notes.locale.en-US.yaml")).isRegularFile();
        assertThat(Files.readAllLines(folder.resolve("ExampleLtd.Notes.installer.yaml"))).containsAll(List.of(
                "  InstallerUrl: " + '"' + "https://example.com/notes/v1.2.3/" + installer.getFileName() + '"',
                "  InstallerSha256: " + Checksum.sha256(installer).toUpperCase(Locale.ROOT)));
        try (Stream<Path> made = Files.list(first)) {
            assertThat(made.map(each -> each.getFileName().toString()))
                    .containsExactlyInAnyOrder("manifests", installer.getFileName().toString());
        }
    }

    @Test
    @Order(2)
    @DisplayName("installed, the command's folder is on the user's path, with a Java of its own and none of the app's secrets")
    void isInstalledOnThePath() throws Exception {
        install(first);

        assertThat(usersPath()).contains(INSTALLED.toString());
        assertThat(INSTALLED.resolve("runtime/bin/java.dll")).isRegularFile();
        assertThat(INSTALLED.resolve("app/jebol-app/main.reb")).isRegularFile();
        assertThat(INSTALLED.resolve("app/jebol-app/.env")).doesNotExist();
    }

    @Test
    @Order(3)
    @DisplayName("the command prints where it is typed, has that folder, ends with the app's status and registers nothing")
    void theCommandStartsTheApp() throws Exception {
        Ended ended = type("add", "two words");

        assertThat(ended.output()).contains("""
                heard ["add" "two words"]""", "from the folder it is typed in");
        assertThat(ended.status()).isEqualTo(3);
        assertThat(isRegistered()).isFalse();
    }

    @Test
    @Order(4)
    @DisplayName("upgraded, the command still runs and its folder is on the path once")
    void staysOnThePathWhenUpgraded() throws Exception {
        install(second);

        assertThat(usersPath()).containsOnlyOnce(INSTALLED.toString());
        assertThat(type("again").status()).isEqualTo(3);
    }

    @Test
    @Order(5)
    @DisplayName("removed, its folder is gone from the disk and the path, and so is what the app registered with Windows")
    void leavesWindowsAsItWas() throws Exception {
        assertThat(run(directory, "reg", "add", REGISTERED, "/f").status()).isZero();

        Ended removed = run(directory, "msiexec", "/x", installerIn(second).toString(), "/qn", "/norestart");

        assertThat(removed.status()).isZero();
        assertThat(usersPath()).doesNotContain(INSTALLED.toString());
        assertThat(INSTALLED).doesNotExist();
        assertThat(isRegistered()).isFalse();
    }
}
