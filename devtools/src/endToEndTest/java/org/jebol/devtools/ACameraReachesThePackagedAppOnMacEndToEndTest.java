package org.jebol.devtools;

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
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_MAC, because = "macOS's own AVFoundation, whose prompt is pressed through its accessibility")
class ACameraReachesThePackagedAppOnMacEndToEndTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final Duration PROMPT_PATIENCE = Duration.ofSeconds(30);
    private static final Duration LEFTOVER_PATIENCE = Duration.ofSeconds(3);
    private static final int MOST_LEFTOVER_PROMPTS = 5;
    private static final String PROMPTS = "UserNotificationCenter";
    private static final String ALLOW = "Allow";
    private static final String REFUSE = "Don’t Allow";
    private static final String A_STILL_OR_NO_CAMERA = "camera \\d+x\\d+|no camera no-service camera";
    private static final Path INSTALLED = Path.of(System.getProperty("user.home"), "Applications",
            TheExampleApp.TITLE + ".app");
    private static final Path SAVED_STATE = Path.of(System.getProperty("user.home"),
            "Library/Saved Application State", TheExampleApp.IDENTITY + ".savedState");
    private static final String MAIN = """
            REBOL []
            shot: try [read camera://]
            write %camera.txt either error? shot [
                rejoin ["no camera " shot/id " " shot/arg1]
            ][
                rejoin ["camera " shot/size]
            ]
            quit
            """;

    @TempDir
    static Path scratch;

    @BeforeAll
    static void installTheApp() throws Exception {
        Path launcher = AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.packagedLauncher(scratch, MAIN, Map.of());
        Path bundle = launcher.getParent().getParent().getParent();
        assertThat(new ProcessBuilder("rm", "-rf", INSTALLED.toString()).start().waitFor()).isZero();
        Files.createDirectories(INSTALLED.getParent());
        assertThat(new ProcessBuilder("ditto", bundle.toString(), INSTALLED.toString()).start().waitFor()).isZero();
        Files.createDirectories(theAppsStore());
        assertThat(new ProcessBuilder("rm", "-rf", SAVED_STATE.toString()).start().waitFor()).isZero();
        assertThat(new ProcessBuilder("defaults", "write", TheExampleApp.IDENTITY, "ApplePersistenceIgnoreState",
                "-bool", "YES").start().waitFor()).isZero();
    }

    @AfterAll
    static void uninstallTheApp() throws Exception {
        Files.deleteIfExists(theAppsStore().resolve("camera.txt"));
        forgetTheAnswer();
        assertThat(new ProcessBuilder("rm", "-rf", INSTALLED.toString()).start().waitFor()).isZero();
    }

    @BeforeEach
    void startUnasked() throws Exception {
        Files.deleteIfExists(theAppsStore().resolve("camera.txt"));
        forgetTheAnswer();
        answerPromptsLeftByEarlierApps();
    }

    @AfterEach
    void stopTheApp() throws Exception {
        new ProcessBuilder("pkill", "-f", INSTALLED.resolve("Contents/MacOS").toString()).start().waitFor();
    }

    private static void forgetTheAnswer() throws Exception {
        new ProcessBuilder("tccutil", "reset", "Camera", TheExampleApp.IDENTITY).start().waitFor();
    }

    private static void answerPromptsLeftByEarlierApps() throws Exception {
        for (int answered = 0; answered < MOST_LEFTOVER_PROMPTS; answered++) {
            if (MacAccessibility.in(PROMPTS).startPressingNamed(REFUSE, LEFTOVER_PATIENCE).pressedIfShown()
                    .isEmpty()) {
                return;
            }
        }
    }

    private static Path theAppsStore() {
        return AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.theAppsStore();
    }

    private static String openAndAnswer(String answer) throws Exception {
        MacAccessibility.Pressing prompt = MacAccessibility.in(PROMPTS).startPressingNamed(answer, PROMPT_PATIENCE);
        assertThat(new ProcessBuilder("open", "-n", INSTALLED.toString()).start().waitFor()).isZero();
        assertThat(prompt.pressedIfShown()).as("the camera prompt's " + answer + " button").isPresent();
        return waitForTheShot();
    }

    private static String waitForTheShot() throws IOException, InterruptedException {
        Path store = theAppsStore();
        Path written = store.resolve("camera.txt");
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written) || Files.size(written) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the app wrote no camera.txt within " + PATIENCE_SECONDS + " seconds")
                        .isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        return Files.readString(written, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("the packaged app asks for the camera, and once allowed takes a still, or hears no-service on a Mac with none")
    void allowedTakesAStill() throws Exception {
        assertThat(openAndAnswer(ALLOW)).matches(A_STILL_OR_NO_CAMERA);
    }

    @Test
    @DisplayName("the user refusing the camera is cannot-open")
    void refusedIsCannotOpen() throws Exception {
        assertThat(openAndAnswer(REFUSE)).isEqualTo("no camera cannot-open camera://");
    }
}
