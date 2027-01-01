package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "APT, dpkg and the key it checks with are Linux's")
class TheAptPackageTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final int JAVA_OF_THE_BUILD = Runtime.version().feature();
    private static final String KEY_OF_THE_MAKER = "Example Ltd <dev@example.com>";
    private static final String DEB = "notes-cli_1.2.3_all.deb";

    private record Ended(int status, String output) {
    }

    @TempDir
    static Path directory;

    private static Path keys;
    private static Path repository;
    private static Path unpacked;
    private static String said;

    @BeforeAll
    static void packageTheApp() throws Exception {
        keys = Files.createDirectory(directory.resolve("keys"),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        succeed("gpg", "--batch", "--passphrase", "", "--quick-generate-key", KEY_OF_THE_MAKER, "ed25519", "sign", "never");
        Path app = directory.resolve("app");
        ATestApp.completeIn(app)
                .withAppReb(ATestApp.COMPLETE_APP_REB + """
                        files:      machine
                        command:    notes-cli
                        repository: https://example.com/apt
                        """)
                .withFile("pages/überschrift.txt", "eine Seite")
                .withFile(".env", "PASSWORD=secret")
                .withFile("apt-signing.properties", "key=dev@example.com");
        said = succeed(JAVA, "-cp", System.getProperty("java.class.path"), DevtoolsCommand.class.getName(),
                "package", "--apt", app.toString());
        repository = app.resolve("build/jebol/apt/repository");
        unpacked = directory.resolve("unpacked");
        succeed("dpkg-deb", "--extract", repository.resolve(DEB).toString(), unpacked.toString());
    }

    @AfterAll
    static void stopTheKeysAgent() throws Exception {
        succeed("gpgconf", "--kill", "all");
    }

    private static Ended run(String... command) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(command).redirectErrorStream(true).directory(directory.toFile());
        starting.environment().put("GNUPGHOME", keys.toString());
        Process running = starting.start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), output);
    }

    private static String succeed(String... command) throws IOException, InterruptedException {
        Ended ended = run(command);
        assertThat(ended.status()).as(ended.output()).isZero();
        return ended.output();
    }

    private static String field(String name) throws IOException, InterruptedException {
        return succeed("dpkg-deb", "--field", repository.resolve(DEB).toString(), name).strip();
    }

    private static String checksum(String file) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(repository.resolve(file))));
    }

    @Test
    @DisplayName("an app of R3's Core product depends on the part of Java that opens no window")
    void aCoreAppNeedsTheHeadlessPart() throws Exception {
        Path app = directory.resolve("core");
        ATestApp.smallestIn(app).withAppReb(ATestApp.SMALLEST_APP_REB + """
                        product:    core
                        command:    notes
                        repository: https://example.com/apt/
                        """)
                .withFile("apt-signing.properties", "key=dev@example.com");

        succeed(JAVA, "-cp", System.getProperty("java.class.path"), DevtoolsCommand.class.getName(),
                "package", "--apt", app.toString());

        assertThat(succeed("dpkg-deb", "--field",
                app.resolve("build/jebol/apt/repository/notes_1.2.3_all.deb").toString(), "Depends").strip())
                .isEqualTo("openjdk-" + JAVA_OF_THE_BUILD + "-jre-headless");
    }

    @Test
    @DisplayName("the package is named by the command, runs on any processor, and depends on the Java of the build rather than carrying it")
    void thePackageSaysWhatItIs() throws Exception {
        assertThat(field("Package")).isEqualTo("notes-cli");
        assertThat(field("Version")).isEqualTo("1.2.3");
        assertThat(field("Architecture")).isEqualTo("all");
        assertThat(field("Depends")).isEqualTo("openjdk-" + JAVA_OF_THE_BUILD + "-jre");
        assertThat(field("Maintainer")).isEqualTo(KEY_OF_THE_MAKER);
        assertThat(field("Homepage")).isEqualTo("https://example.com/notes");
        assertThat(field("Description")).isEqualTo("Quick notes that sync nowhere");
    }

    @Test
    @DisplayName("everything is root's, the command can be run, and the app's secrets are not there")
    void theFilesAreRoots() throws Exception {
        List<String> listed = succeed("dpkg-deb", "--contents", repository.resolve(DEB).toString()).lines().toList();

        assertThat(listed).allMatch(line -> line.contains(" root/root "));
        assertThat(listed).anyMatch(line -> line.startsWith("-rwxr-xr-x") && line.endsWith(" ./usr/bin/notes-cli"));
        assertThat(listed).anyMatch(line -> line.startsWith("-rw-r--r--")
                && line.endsWith(" ./usr/share/notes-cli/jebol-sqlite.jar"));
        assertThat(listed).noneMatch(line -> line.endsWith(".env") || line.endsWith("-signing.properties")
                || line.endsWith("/java"));
        assertThat(unpacked.resolve("usr/share/notes-cli/jebol-app/pages/überschrift.txt")).hasContent("eine Seite");
    }

    @Test
    @DisplayName("typed, the app has the folder it is typed in; from the menu it has only its own")
    void theMenuDoesNotGiveAFolder() throws Exception {
        String entry = Files.readString(unpacked.resolve("usr/share/applications/com.example.notes.desktop"));

        assertThat(unpacked.resolve("usr/bin/notes-cli")).content().contains("-Djebol.started=typed");
        assertThat(unpacked.resolve("usr/share/notes-cli/launch")).content().doesNotContain("jebol.started");
        assertThat(entry.lines()).contains("Name=Notes", "Exec=/usr/share/notes-cli/launch", "Icon=com.example.notes",
                "DBusActivatable=true").noneMatch(line -> line.contains("/opt/"));
        assertThat(unpacked.resolve("usr/share/icons/hicolor/256x256/apps/com.example.notes.png")).isRegularFile();
        assertThat(unpacked.resolve("usr/share/dbus-1/services/com.example.notes.service")).content()
                .contains("Exec=/usr/share/notes-cli/launch");
    }

    @Test
    @DisplayName("the index has the package's checksum and size, and the signed list has the index's")
    void theIndexIsOfThePackage() throws Exception {
        String index = Files.readString(repository.resolve("Packages"));
        String release = Files.readString(repository.resolve("InRelease"));

        assertThat(index).startsWith("Package: notes-cli\n").contains(
                "Filename: " + DEB + "\n",
                "Size: " + Files.size(repository.resolve(DEB)) + "\n",
                "SHA256: " + checksum(DEB) + "\n");
        assertThat(release).contains(
                " " + checksum("Packages") + " " + Files.size(repository.resolve("Packages")) + " Packages\n",
                " " + checksum("Packages.gz") + " " + Files.size(repository.resolve("Packages.gz")) + " Packages.gz\n");
    }

    @Test
    @DisplayName("the one file a user installs names the repository and carries the key its list is signed with")
    void theSourcesCarryTheKey() throws Exception {
        List<String> sources = Files.readAllLines(repository.resolve("notes-cli.sources"));
        assertThat(sources).startsWith("Types: deb", "URIs: https://example.com/apt/", "Suites: /", "Signed-By:");

        String key = sources.stream().skip(4).map(line -> line.substring(1)).map(line -> line.equals(".") ? "" : line)
                .collect(Collectors.joining("\n", "", "\n"));
        Path armoured = Files.writeString(directory.resolve("key.asc"), key);
        Path ring = directory.resolve("key.gpg");
        succeed("gpg", "--batch", "--yes", "--dearmor", "--output", ring.toString(), armoured.toString());
        assertThat(succeed("gpgv", "--keyring", ring.toString(), repository.resolve("InRelease").toString()))
                .contains("Good signature", KEY_OF_THE_MAKER);
        assertThat(key).doesNotContain("PRIVATE");
    }

    @Test
    @DisplayName("the build says where the folder goes")
    void theBuildSaysWhereItGoes() {
        assertThat(said).contains(repository.toString(), "https://example.com/apt/");
    }

    @Test
    @DisplayName("with no key named nothing is made, and how to make one is said")
    void aKeyIsNeeded() throws Exception {
        Path app = directory.resolve("unsigned");
        ATestApp.smallestIn(app).withAppReb(ATestApp.SMALLEST_APP_REB + """
                command:    notes
                repository: https://example.com/apt/
                """);
        List<String> command = new ArrayList<>(List.of(JAVA, "-cp", System.getProperty("java.class.path"),
                DevtoolsCommand.class.getName(), "package", "--apt", app.toString()));

        Ended ended = run(command.toArray(String[]::new));

        assertThat(ended.status()).isEqualTo(1);
        assertThat(ended.output()).contains("apt-signing.properties", "JEBOL_APT_KEY", "gpg --quick-generate-key");
        assertThat(app.resolve("build")).doesNotExist();
    }
}
