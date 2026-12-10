package org.jebol.devtools;

import org.jebol.adapter.host.ALoopbackCamera;
import org.jebol.application.ColourBars;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "the camera on Linux is V4L2's, read here from a v4l2loopback device")
class ACameraReachesThePackagedAppOnLinuxEndToEndTest {

    private static final long PATIENCE_SECONDS = 90;
    private static final ColourBars BARS = new ColourBars(640, 480);
    private static final Path DATA_HOME = Path.of(System.getProperty("user.home"), ".local/share");
    private static final String MAIN = """
            REBOL []
            number: none
            attempt [foreach cam query camera:// 'devices [if cam/name = "%s" [number: cam/id]]]
            shot: try [read to url! join camera:// number]
            write %%camera.txt either error? shot [
                rejoin ["no camera " shot/id " " shot/arg1]
            ][
                rejoin ["camera " shot/size " " mold %s]
            ]
            quit
            """.formatted(ALoopbackCamera.LABEL, BARS.sampleBarCentresInRebol("shot").strip());

    @TempDir
    static Path scratch;

    private static Path launcher;
    private ALoopbackCamera loopback;

    @BeforeAll
    static void packageTheApp() throws Exception {
        launcher = unpack(packaged());
    }

    @AfterAll
    static void forgetTheAppsStore() throws IOException {
        Files.deleteIfExists(theAppsStore().resolve("camera.txt"));
    }

    @BeforeEach
    void showBars() throws Exception {
        Files.createDirectories(theAppsStore());
        Files.deleteIfExists(theAppsStore().resolve("camera.txt"));
        loopback = ALoopbackCamera.startShowing(BARS);
    }

    @AfterEach
    void stopShowing() {
        loopback.close();
    }

    private static Path packaged() throws IOException {
        TheExampleApp example = TheExampleApp.copiedInto(scratch);
        Files.writeString(example.directory().resolve("main.reb"), MAIN);
        example.run("packageDeb");
        try (Stream<Path> made = Files.list(example.directory().resolve("build/jebol/linux/package"))) {
            return made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
    }

    private static Path unpack(Path deb) throws Exception {
        Path root = deb.resolveSibling("root");
        assertThat(new ProcessBuilder("dpkg-deb", "-x", deb.toString(), root.toString()).start().waitFor()).isZero();
        return root.resolve("opt/" + TheExampleApp.IDENTITY + "/bin/notes");
    }

    private static Path theAppsStore() {
        return DATA_HOME.resolve(TheExampleApp.IDENTITY);
    }

    private static String run(Path launcher) throws Exception {
        Process running = new ProcessBuilder(launcher.toString()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(running.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)).as("the app quit").isTrue();
        return Files.readString(theAppsStore().resolve("camera.txt"), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a packaged app reads a still of the bars written into the loopback camera, through V4L2, asking nobody")
    void readsTheBars() throws Exception {
        String answer = run(launcher);

        assertThat(answer).startsWith("camera 640x480 ");
        ColourBars.assertBars(answer);
    }
}
