package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "jpackage makes a Windows app only on Windows")
class TheWindowsPackageTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String NEEDS_WIX = "needs the WiX toolset";

    private record Ended(int status, String output) {
    }

    @TempDir
    Path directory;

    private Path app;

    @BeforeEach
    void writeTheApp() throws IOException {
        app = directory.resolve("app");
        ATestApp.smallestIn(app).withFile("main.reb", "Rebol [] print 1");
    }

    private Ended packageWith(String option, boolean hasWix) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(JAVA, "-cp", System.getProperty("java.class.path"),
                DevtoolsCommand.class.getName(), "package", option, app.toString()).redirectErrorStream(true);
        if (!hasWix) {
            hideWix(starting);
        }
        Process running = starting.start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), output);
    }

    private void hideWix(ProcessBuilder starting) {
        String nowhere = directory.resolve("nowhere").toString();
        starting.command().add(1, "-Duser.home=" + nowhere);
        starting.environment().keySet().removeIf(name -> name.equalsIgnoreCase("PATH"));
        starting.environment().put("PATH", Path.of(System.getenv("SystemRoot"), "System32").toString());
        starting.environment().put("USERPROFILE", nowhere);
        starting.environment().put("ProgramFiles", nowhere);
        starting.environment().put("ProgramFiles(x86)", nowhere);
        starting.environment().put("JAVA_TOOL_OPTIONS", "-Duser.home=" + nowhere.replace('\\', '/'));
    }

    private List<String> listMade() throws IOException {
        try (Stream<Path> made = Files.list(app.resolve("build/jebol/windows/package"))) {
            return made.map(each -> each.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    @DisplayName("an app whose entry has a space in its name is started with that name whole")
    void startsAnEntryWithASpaceInItsName() throws Exception {
        Files.writeString(app.resolve("app.reb"), Files.readString(app.resolve("app.reb")) + """

                entry: %"my main.reb"
                """);
        Files.writeString(app.resolve("my main.reb"), "Rebol [] print 1");

        Ended ended = packageWith("--windows", false);

        assertThat(ended.status()).as(ended.output()).isZero();
        assertThat(app.resolve("build/jebol/windows/package/Notes/app/Notes.cfg")).content()
                .contains("java-options=-Djebol.entry=my main.reb");
    }

    @Test
    @DisplayName("without WiX the app's folder is made and zipped, and the person is told what the installer needs")
    void needsNoWixForItsFolder() throws Exception {
        Ended ended = packageWith("--windows", false);

        assertThat(ended.status()).as(ended.output()).isZero();
        assertThat(listMade()).containsExactly("Notes", "Notes-1.2.3.zip");
        assertThat(ended.output()).contains(NEEDS_WIX, "dotnet tool install --global wix", "Notes-1.2.3.zip");
        try (ZipFile zip = new ZipFile(app.resolve("build/jebol/windows/package/Notes-1.2.3.zip").toFile())) {
            assertThat(zip.stream().map(entry -> entry.getName()))
                    .contains("Notes/Notes.exe", "Notes/app/jebol.jar", "Notes/runtime/bin/java.exe")
                    .allMatch(name -> name.startsWith("Notes/"));
        }
    }

    @Test
    @DisplayName("with WiX the installer is made too, and nothing is said of what it needs")
    void makesTheInstallerWithWix() throws Exception {
        Ended ended = packageWith("--windows", true);

        assertThat(ended.status()).as(ended.output()).isZero();
        assertThat(listMade()).containsExactly("Notes", "Notes-1.2.3.exe", "Notes-1.2.3.zip");
        assertThat(ended.output()).doesNotContain(NEEDS_WIX);
    }

    @Test
    @DisplayName("a service is only an installer, so without WiX it is refused, saying how to get it")
    void refusesAServiceWithoutWix() throws Exception {
        Ended ended = packageWith("--service", false);

        assertThat(ended.status()).isNotZero();
        assertThat(ended.output()).contains(NEEDS_WIX, "dotnet tool install --global wix");
    }
}
