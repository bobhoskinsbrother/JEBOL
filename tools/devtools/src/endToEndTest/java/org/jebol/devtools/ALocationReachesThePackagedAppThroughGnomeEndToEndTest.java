package org.jebol.devtools;

import org.jebol.testing.Needs;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_LINUX, requires = Needs.GNOME_DESKTOP,
        because = "GeoClue, through GNOME's own location agent and its switch")
class ALocationReachesThePackagedAppThroughGnomeEndToEndTest {

    private static final long PATIENCE_SECONDS = 90;
    private static final String A_COARSE_POSITION = "located -?\\d+(\\.\\d+)? -?\\d+(\\.\\d+)? coarse";
    private static final Path DATA_HOME = Path.of(System.getProperty("user.home"), ".local/share");
    private static final Path DESKTOP_ENTRY = DATA_HOME.resolve("applications/" + TheExampleApp.IDENTITY + ".desktop");
    private static final String MAIN = """
            REBOL []
            here: try [read location://]
            write %located.txt either error? here [
                rejoin ["not located " here/id " " here/arg1]
            ][
                rejoin ["located " here/latitude " " here/longitude " " here/precision]
            ]
            quit
            """;

    @TempDir
    static Path scratch;

    private static Path launcher;
    private static boolean wasOn;

    @BeforeAll
    static void installTheAppForThisUser() throws Exception {
        Path root = scratch.resolve("root");
        launcher = root.resolve("opt/" + TheExampleApp.IDENTITY + "/bin/notes");
        Files.createDirectories(DESKTOP_ENTRY.getParent());
        Files.writeString(DESKTOP_ENTRY, """
                [Desktop Entry]
                Type=Application
                Name=%s
                Exec=%s
                X-Geoclue-Reason=Shows where you are when you ask
                """.formatted(TheExampleApp.TITLE, launcher));
        TheExampleApp example = TheExampleApp.copiedInto(scratch);
        Files.writeString(example.directory().resolve("main.reb"), MAIN);
        example.run("packageDeb");
        Path deb;
        try (Stream<Path> made = Files.list(example.directory().resolve("build/jebol/linux/package"))) {
            deb = made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
        assertThat(new ProcessBuilder("dpkg-deb", "-x", deb.toString(), root.toString()).start().waitFor()).isZero();
        wasOn = isLocationOn();
    }

    @AfterAll
    static void uninstallTheApp() throws Exception {
        Files.deleteIfExists(DESKTOP_ENTRY);
        switchLocation(wasOn);
    }

    @BeforeEach
    void startWithLocationOn() throws Exception {
        Files.createDirectories(theAppsStore());
        Files.deleteIfExists(theAppsStore().resolve("located.txt"));
        switchLocation(true);
    }

    private static boolean isLocationOn() throws Exception {
        Process asked = new ProcessBuilder("gsettings", "get", "org.gnome.system.location", "enabled").start();
        String answer = new String(asked.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        assertThat(asked.waitFor()).isZero();
        return Boolean.parseBoolean(answer);
    }

    private static void switchLocation(boolean on) throws Exception {
        assertThat(new ProcessBuilder("gsettings", "set", "org.gnome.system.location", "enabled", String.valueOf(on))
                .inheritIO().start().waitFor()).isZero();
    }

    private static Path theAppsStore() {
        return DATA_HOME.resolve(TheExampleApp.IDENTITY);
    }

    private static Process start() throws IOException {
        return new ProcessBuilder(launcher.toString()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }

    private static String located(Process running) throws Exception {
        assertThat(running.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).as("the app quit").isTrue();
        return Files.readString(theAppsStore().resolve("located.txt"), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("location on in GNOME's settings answers a coarse position, as GeoClue asks nobody for an app outside a sandbox")
    void onAnswersThePosition() throws Exception {
        assertThat(located(start())).matches(A_COARSE_POSITION);
    }

    @Test
    @DisplayName("location switched off in GNOME's settings is no-service")
    void offIsNoService() throws Exception {
        switchLocation(false);

        assertThat(located(start())).isEqualTo("not located no-service location");
    }
}
