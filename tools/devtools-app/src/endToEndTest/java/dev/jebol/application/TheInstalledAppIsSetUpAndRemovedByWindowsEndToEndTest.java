package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@Tag("opens-a-real-window")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@RunsOn(value = DESKTOP_WINDOWS, because = "the setup program is Windows' alone")
class TheInstalledAppIsSetUpAndRemovedByWindowsEndToEndTest {

    private static final String TITLE = "JEBOL Devtools";
    private static final String IDENTITY = "dev.jebol.devtools";
    private static final String REGISTERED = "HKCU\\Software\\Classes\\AppUserModelId\\" + IDENTITY;
    private static final Path INSTALLED = folderIn("LOCALAPPDATA").resolve(TITLE);
    private static final Path SHORTCUT = folderIn("APPDATA")
            .resolve("Microsoft/Windows/Start Menu/Programs/JEBOL").resolve(TITLE + ".lnk");
    private static final Path OWN_FILES = folderIn("APPDATA").resolve(IDENTITY);
    private static final Path OWN_FILE = OWN_FILES.resolve("written-by-a-test.txt");
    private static final String FIRST = System.getProperty("jebol.release");
    private static final String SECOND = FIRST.replaceFirst("\\d+$", "99");

    private static final Path UNFINISHED = folderIn("LOCALAPPDATA").resolve("jebol-devtools-setup-test-unfinished");
    private static final String HAD_FILES = "the app's own files were there before";

    @TempDir
    static Path directory;

    private static Path second;

    private static Path folderIn(String variable) {
        return Path.of(String.valueOf(System.getenv(variable)));
    }

    @BeforeAll
    static void packageTheNextRelease() throws Exception {
        leaveWindowsAsItWas();
        assertThat(installedVersions()).as(TITLE + " is installed already: remove it in Windows' settings first").isEmpty();
        Files.writeString(UNFINISHED, Files.isDirectory(OWN_FILES) ? HAD_FILES : "");

        Path app = Path.of(System.getProperty("jebol.devtoolsApp"));
        Path next = Files.createDirectory(directory.resolve("next"));
        Files.copy(app.resolve("icon.png"), next.resolve("icon.png"));
        Path installer = Files.createDirectory(next.resolve("windows"));
        for (String each : List.of("os-condition.wxf", "overrides.wxi")) {
            Files.copy(app.resolve("windows").resolve(each), installer.resolve(each));
        }
        String declaration = Files.readString(app.resolve("app.reb"));
        String renumbered = declaration.replaceFirst("(?m)^build:.*$", "build: 99");
        assertThat(renumbered).isNotEqualTo(declaration);
        Files.writeString(next.resolve("app.reb"), renumbered);
        Files.writeString(next.resolve("main.reb"), """
                REBOL []
                print "the next release"
                """);
        UnpackedDevtoolsApp.run(directory, System.getProperty("jebol.releaseJava"), "-cp",
                System.getProperty("java.class.path"), "dev.jebol.devtools.DevtoolsPackages", next.toString());
        second = UnpackedDevtoolsApp.findMade(next.resolve("build/jebol/windows/package"), ".exe");
    }

    @AfterAll
    static void leaveWindowsAsItWas() throws Exception {
        if (Files.exists(UNFINISHED)) {
            removeInstalled();
            describeQuietly("reg", "delete", REGISTERED, "/f").start().waitFor();
            Files.deleteIfExists(OWN_FILE);
            if (!Files.readString(UNFINISHED).equals(HAD_FILES)) {
                Files.deleteIfExists(OWN_FILES);
            }
            Files.delete(UNFINISHED);
        }
    }

    private static ProcessBuilder describeQuietly(String... command) {
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
    }

    private static String askWindows(String question) throws Exception {
        return UnpackedDevtoolsApp.run(directory, "powershell", "-NoProfile", "-Command", """
                $ErrorActionPreference = 'Stop'
                $installer = New-Object -ComObject WindowsInstaller.Installer
                foreach ($product in $installer.ProductsEx('', '', 7)) {
                    if ($product.InstallProperty('ProductName') -eq '%s') { %s }
                }
                """.formatted(TITLE, question)).strip();
    }

    private static List<String> installedVersions() throws Exception {
        return askWindows("$product.InstallProperty('VersionString')").lines().toList();
    }

    private static void removeInstalled() throws Exception {
        List<String> products = askWindows(
                "$product.GetType().InvokeMember('ProductCode', 'GetProperty', $null, $product, $null)").lines().toList();
        for (String product : products) {
            UnpackedDevtoolsApp.run(directory, "msiexec", "/x", product, "/qn", "/norestart");
        }
    }

    private static Path findCarriedTools() {
        return INSTALLED.resolve("app/jebol-app/tools/jebol-devtools.jar");
    }

    @Test
    @Order(1)
    @DisplayName("set up, it is in the Start menu with its own Java, and its tools are the release's")
    void isSetUp() throws Exception {
        Path setup = UnpackedDevtoolsApp.findMade(Path.of(System.getProperty("jebol.devtoolsPackages")), ".exe");
        UnpackedDevtoolsApp.run(directory, setup.toString(), "/quiet");

        assertThat(installedVersions()).containsExactly(FIRST);
        assertThat(SHORTCUT).isRegularFile();
        assertThat(INSTALLED.resolve(TITLE + ".exe")).isRegularFile();
        assertThat(UnpackedDevtoolsApp.run(directory, INSTALLED.resolve("runtime/bin/java.exe").toString(), "-jar",
                findCarriedTools().toString(), "version")).startsWith("JEBOL " + FIRST + ",");
    }

    @Test
    @Order(2)
    @DisplayName("a release whose fourth number alone is higher takes its place, and leaves none of its files")
    void isUpgraded() throws Exception {
        UnpackedDevtoolsApp.run(directory, second.toString(), "/quiet");

        assertThat(installedVersions()).containsExactly(SECOND);
        assertThat(SHORTCUT).isRegularFile();
        assertThat(INSTALLED.resolve("app/jebol-app/main.reb")).content().contains("the next release");
        assertThat(findCarriedTools()).doesNotExist();
    }

    @Test
    @Order(3)
    @DisplayName("removed, it is gone from the disk, the Start menu and the registry, and the files it wrote stay")
    void isRemoved() throws Exception {
        Files.createDirectories(OWN_FILES);
        Files.writeString(OWN_FILE, "its user's");
        UnpackedDevtoolsApp.run(directory, "reg", "add", REGISTERED, "/v", "DisplayName", "/d", TITLE, "/f");

        removeInstalled();

        assertThat(installedVersions()).isEmpty();
        assertThat(INSTALLED).doesNotExist();
        assertThat(SHORTCUT).doesNotExist();
        assertThat(describeQuietly("reg", "query", REGISTERED).start().waitFor()).isNotZero();
        assertThat(OWN_FILE).content().isEqualTo("its user's");
    }
}
