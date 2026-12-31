package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "WinGet installs a Windows program, which jpackage makes there alone")
class TheWingetPackageTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String IDENTITY = "dev.jebol.winget.notes";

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

    private static Path packages;
    private static Path unpacked;
    private static Path zip;

    @BeforeAll
    static void packageTheApp() throws Exception {
        Path app = directory.resolve("app");
        ATestApp.smallestIn(app).withAppReb(ATestApp.SMALLEST_APP_REB.replace("com.example.notes", IDENTITY) + """
                files:     machine
                command:   notes-cli
                downloads: https://example.com/notes/v:version/
                licence:   "MIT"
                """).withFile("main.reb", SAYS_WHAT_IT_HEARD).withFile(".env", "PASSWORD=secret");
        Ended made = run(directory, JAVA, "-cp", System.getProperty("java.class.path"), DevtoolsCommand.class.getName(),
                "package", "--winget", app.toString());
        assertThat(made.status()).as(made.output()).isZero();
        packages = app.resolve("build/jebol/winget/package");
        zip = packages.resolve("notes-cli-1.2.3-" + PackageWinget.architectureOf(System.getProperty("os.arch")) + ".zip");
        unpacked = directory.resolve("unpacked here");
        try (ZipFile opened = new ZipFile(zip.toFile())) {
            for (var each : opened.stream().toList()) {
                Path target = unpacked.resolve(each.getName());
                Files.createDirectories(target.getParent());
                Files.copy(opened.getInputStream(each), target);
            }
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

    @Test
    @DisplayName("the command prints where it is typed, has that folder, ends with the app's status and leaves nothing in the registry")
    void theCommandStartsTheApp() throws Exception {
        Path typedIn = Files.createDirectories(directory.resolve("typed in"));
        Files.writeString(typedIn.resolve("typed.txt"), "from the folder it is typed in");

        Ended ended = run(typedIn, unpacked.resolve("notes-cli.exe").toString(), "add", "two words");

        assertThat(ended.output()).contains("""
                heard ["add" "two words"]""", "from the folder it is typed in");
        assertThat(ended.status()).isEqualTo(3);
        assertThat(run(directory, "reg", "query", "HKCU\\Software\\Classes\\AppUserModelId\\" + IDENTITY).status()).isEqualTo(1);
    }

    @Test
    @DisplayName("the zip carries its own Java and none of the app's secrets")
    void theZipCarriesJava() {
        assertThat(unpacked.resolve("runtime/bin/java.dll")).isRegularFile();
        assertThat(unpacked.resolve("app/jebol-app/main.reb")).isRegularFile();
        assertThat(unpacked.resolve("app/jebol-app/.env")).doesNotExist();
    }

    @Test
    @DisplayName("the three manifests are where Microsoft's repository keeps them, with the zip's address and checksum")
    void theManifestsNameTheZip() throws Exception {
        Path folder = packages.resolve("manifests/e/ExampleLtd/Notes/1.2.3");

        assertThat(folder.resolve("ExampleLtd.Notes.yaml")).isRegularFile();
        assertThat(folder.resolve("ExampleLtd.Notes.locale.en-US.yaml")).isRegularFile();
        assertThat(Files.readAllLines(folder.resolve("ExampleLtd.Notes.installer.yaml"))).containsAll(List.of(
                "  InstallerUrl: " + '"' + "https://example.com/notes/v1.2.3/" + zip.getFileName() + '"',
                "  InstallerSha256: " + Checksum.sha256(zip).toUpperCase(Locale.ROOT)));
        try (var made = Files.list(packages)) {
            assertThat(made.map(each -> each.getFileName().toString()))
                    .containsExactlyInAnyOrder("manifests", zip.getFileName().toString());
        }
    }
}
