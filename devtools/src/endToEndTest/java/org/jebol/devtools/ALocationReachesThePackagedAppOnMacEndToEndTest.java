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
@RunsOn(value = TestTarget.DESKTOP_MAC, because = "macOS's own CoreLocation, whose prompt is pressed through its accessibility")
class ALocationReachesThePackagedAppOnMacEndToEndTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final Duration PROMPT_PATIENCE = Duration.ofSeconds(30);
    private static final Duration LEFTOVER_PATIENCE = Duration.ofSeconds(3);
    private static final int MOST_LEFTOVER_PROMPTS = 5;
    private static final String PROMPTS = "CoreLocationAgent";
    private static final String PROMPT_ANSWER = "Allow";
    private static final Path INSTALLED = Path.of(System.getProperty("user.home"), "Applications",
            TheExampleApp.TITLE + ".app");
    private static final Path SAVED_STATE = Path.of(System.getProperty("user.home"),
            "Library/Saved Application State", TheExampleApp.IDENTITY + ".savedState");
    private static final String MAIN = """
            REBOL []
            here: try [read location://]
            write %located.txt either error? here [
                rejoin ["not located " here/id " " here/arg1]
            ][
                rejoin ["located " here/precision " " here/accuracy]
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
        ignoreWindowsLeftByKilledApps();
    }

    private static void ignoreWindowsLeftByKilledApps() throws Exception {
        assertThat(new ProcessBuilder("rm", "-rf", SAVED_STATE.toString()).start().waitFor()).isZero();
        assertThat(new ProcessBuilder("defaults", "write", TheExampleApp.IDENTITY, "ApplePersistenceIgnoreState",
                "-bool", "YES").start().waitFor()).isZero();
    }

    @AfterAll
    static void uninstallTheApp() throws Exception {
        Files.deleteIfExists(theAppsStore().resolve("located.txt"));
        assertThat(new ProcessBuilder("rm", "-rf", INSTALLED.toString()).start().waitFor()).isZero();
    }

    @BeforeEach
    void forgetTheLastRead() throws IOException {
        Files.deleteIfExists(theAppsStore().resolve("located.txt"));
    }

    @AfterEach
    void stopTheApp() throws Exception {
        new ProcessBuilder("pkill", "-f", INSTALLED.resolve("Contents/MacOS").toString()).start().waitFor();
    }

    private static Path theAppsStore() {
        return AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.theAppsStore();
    }

    private static void openTheApp() throws Exception {
        assertThat(new ProcessBuilder("open", "-n", INSTALLED.toString()).start().waitFor()).isZero();
    }

    private static String waitForTheRead() throws IOException, InterruptedException {
        Path store = theAppsStore();
        Path located = store.resolve("located.txt");
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(located) || Files.size(located) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the app wrote no located.txt within " + PATIENCE_SECONDS + " seconds")
                        .isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        return Files.readString(located, StandardCharsets.UTF_8);
    }

    private static void answerPromptsLeftByEarlierApps() throws Exception {
        for (int answered = 0; answered < MOST_LEFTOVER_PROMPTS; answered++) {
            if (MacAccessibility.in(PROMPTS).startPressingNamed(PROMPT_ANSWER, LEFTOVER_PATIENCE).pressedIfShown()
                    .isEmpty()) {
                return;
            }
        }
    }

    @Test
    @DisplayName("the packaged app reads where the Mac is once the user allows it, coarse as location:// asks")
    void readsOnceAllowed() throws Exception {
        answerPromptsLeftByEarlierApps();
        openTheApp();
        MacAccessibility.in(PROMPTS).startPressingNamed(PROMPT_ANSWER, PROMPT_PATIENCE).pressedIfShown();

        assertThat(waitForTheRead()).startsWith("located coarse ");
    }
}
