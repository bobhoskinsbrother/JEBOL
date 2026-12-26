package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@RunsOn(value = TestTarget.DESKTOP_MAC, because = "jpackage builds a .pkg only on macOS")
class TheMacServicePackageTest {

    private static final String DAEMON = "Library/LaunchDaemons/com.example.notes-Notes.plist";

    @TempDir
    static Path directory;

    private static Path pkg;
    private static Path expanded;

    @BeforeAll
    static void packageTheService() throws IOException, InterruptedException {
        AnAppBuild build = AnAppBuild.of(ATestApp.completeIn(directory));
        build.run("packageService");
        try (Stream<Path> found = Files.list(directory.resolve("build/jebol/macos-service/package"))) {
            pkg = found.filter(path -> path.toString().endsWith(".pkg")).findFirst().orElseThrow();
        }
        expanded = directory.resolve("expanded");
        Process expanding = new ProcessBuilder("pkgutil", "--expand-full", pkg.toString(), expanded.toString())
                .redirectErrorStream(true).start();
        assertThat(expanding.waitFor()).isZero();
    }

    @Test
    @DisplayName("the service is a .pkg carrying the app's version")
    void isAPkg() {
        assertThat(pkg.getFileName().toString()).startsWith("Notes").endsWith("-1.2.3.pkg");
    }

    @Test
    @DisplayName("it installs a launchd daemon named for the identity, which starts the installed app's launcher")
    void installsALaunchdDaemon() {
        assertThat(expanded.resolve("Notes-services.pkg/Payload/" + DAEMON)).content()
                .contains("/Applications/Notes.app/Contents/MacOS/Notes");
    }

    @Test
    @DisplayName("and its install script loads that daemon, so it runs at once and at every start")
    void itsInstallScriptLoadsTheDaemon() {
        assertThat(expanded.resolve("Notes-services.pkg/Scripts/postinstall")).content()
                .contains("/bin/launchctl load")
                .contains("/" + DAEMON);
    }

    @Test
    @DisplayName("its launcher starts JEBOL as a packaged service")
    void itsLauncherStartsAService() {
        assertThat(expanded.resolve("Notes-app.pkg/Payload/Notes.app/Contents/app/Notes.cfg")).content()
                .contains("java-options=-Djebol.packaged=com.example.notes")
                .contains("java-options=-Djebol.service=true");
    }

    @Test
    @DisplayName("and lets it hear the trackpad's pinch and rotation, which java.desktop holds without exporting")
    void itsLauncherHearsTheTrackpad() {
        assertThat(expanded.resolve("Notes-app.pkg/Payload/Notes.app/Contents/app/Notes.cfg")).content()
                .contains("java-options=--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED");
    }
}
