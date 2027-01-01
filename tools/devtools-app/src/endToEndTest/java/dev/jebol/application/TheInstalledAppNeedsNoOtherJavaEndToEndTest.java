package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static dev.jebol.testing.OnEachTarget.elsewhere;
import static dev.jebol.testing.OnEachTarget.expected;
import static dev.jebol.testing.OnEachTarget.on;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@Tag("opens-a-real-window")
class TheInstalledAppNeedsNoOtherJavaEndToEndTest {

    private static final String THIS_SYSTEM = expected(on(DESKTOP_MAC, "macos"), on(DESKTOP_WINDOWS, "windows"),
            elsewhere("linux"));
    private static final String FOR_THIS_SYSTEM = expected(on(DESKTOP_MAC, "--mac"), on(DESKTOP_WINDOWS, "--windows"),
            elsewhere("--linux"));

    @TempDir
    static Path scratch;

    private static UnpackedDevtoolsApp app;

    @BeforeAll
    static void unpackTheApp() throws Exception {
        app = UnpackedDevtoolsApp.in(scratch);
    }

    private static String useTools(String... words) throws IOException, InterruptedException {
        return app.use(scratch, words);
    }

    private static Path packageFolderOf(String name) {
        return scratch.resolve(name).resolve("build/jebol").resolve(THIS_SYSTEM).resolve("package");
    }

    @Test
    @DisplayName("an app is made, tested and packaged with the Java the installed app carries, and the package runs on a Java of its own")
    void makesTestsAndPackagesAnApp() throws Exception {
        useTools("new", "notes", FOR_THIS_SYSTEM, "--web", "--id", "com.example.notes");

        assertThat(useTools("test", "notes")).contains("0 failed");
        useTools("package", "notes", FOR_THIS_SYSTEM, "--web");

        Path installed = scratch.resolve("notes-installed");
        UnpackedDevtoolsApp.unpack(UnpackedDevtoolsApp.findMade(packageFolderOf("notes"),
                expected(on(DESKTOP_MAC, ".app"), on(DESKTOP_WINDOWS, ".zip"), elsewhere(".deb"))), installed);
        assertThat(Files.readString(findReleaseFileIn(installed))).contains("java.desktop").doesNotContain("jdk.jlink");
        assertThat(scratch.resolve("notes/build/jebol/web")).isDirectoryRecursivelyContaining("glob:**/index.html");
    }

    private static Path findReleaseFileIn(Path installed) throws IOException {
        try (var inside = Files.walk(installed)) {
            return inside.filter(path -> path.endsWith("release")).findFirst().orElseThrow();
        }
    }

    @Test
    @RunsOn(value = DESKTOP_LINUX, because = "a Mac signs the app's Java as it is made, so the test before this one is it there")
    @DisplayName("an app is packaged though the carried Java's files have changed since it was linked, as signing the app changes them on a Mac")
    void packagesWithAJavaThatWasSigned() throws Exception {
        useTools("new", "signed", "--linux", "--id", "com.example.signed");
        Path library = app.java().resolveSibling("../lib/libzip.so").normalize();
        byte[] asLinked = Files.readAllBytes(library);
        Files.write(library, new byte[]{'s'}, StandardOpenOption.APPEND);
        try {
            useTools("package", "signed", "--linux");
        } finally {
            Files.write(library, asLinked);
        }

        assertThat(UnpackedDevtoolsApp.findMade(packageFolderOf("signed"), ".deb")).isRegularFile();
    }

    @Test
    @DisplayName("the Java it carries has what the dev tools use, and is not a whole JDK")
    void carriesOnlyWhatTheToolsUse() throws Exception {
        List<String> modules = UnpackedDevtoolsApp.run(scratch, app.java().toString(), "--list-modules").lines()
                .map(line -> line.replaceFirst("@.*", "")).toList();

        assertThat(modules).contains("jdk.jlink", "jdk.jpackage", "java.desktop", "java.sql", "java.net.http")
                .doesNotContain("jdk.jshell", "jdk.javadoc", "jdk.jconsole", "jdk.hotspot.agent");
    }

    @Test
    @DisplayName("the tools it carries are the jar that is given out")
    void carriesTheJar() {
        assertThat(app.tools()).hasSameBinaryContentAs(Path.of(System.getProperty("jebol.devtoolsJar")));
    }

    @Test
    @RunsOn(value = DESKTOP_LINUX, because = "only a .deb has these fields")
    @DisplayName("its version is JEBOL's release, and installing it brings the fakeroot that jpackage makes a .deb with")
    void isJebolsReleaseAndBringsFakeroot() throws Exception {
        String release = useTools("version").replaceFirst("(?s)^JEBOL (\\S+),.*", "$1");
        String deb = app.made().toString();

        assertThat(UnpackedDevtoolsApp.run(scratch, "dpkg-deb", "--field", deb, "Version").strip()).isEqualTo(release);
        assertThat(UnpackedDevtoolsApp.run(scratch, "dpkg-deb", "--field", deb, "Depends")).contains("fakeroot");
    }
}
