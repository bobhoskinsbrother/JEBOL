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
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(900)
@RunsOn(value = TestTarget.DESKTOP_MAC, because = "macOS's own notification centre, pressed through its accessibility")
class ANotificationReachesThePackagedAppOnMacEndToEndTest {

    private static final long PATIENCE_SECONDS = 90;
    private static final Duration PROMPT_PATIENCE = Duration.ofSeconds(30);
    private static final String BANNERS = "NotificationCenter";
    private static final String[] NO_WAITING = {"-g"};
    private static final String[] UNTIL_IT_QUITS = {"-g", "-W"};
    private static final String[] IN_FRONT_UNTIL_IT_QUITS = {"-W"};
    private static final String PROMPT_ANSWER = "Allow";
    private static final String TITLE = "Reminder";
    private static final Path INSTALLED = Path.of(System.getProperty("user.home"), "Applications",
            TheExampleApp.TITLE + ".app");
    private static final String MAIN = """
            REBOL []
            n: open notification://
            if exists? %show.txt [
                body: read/string %show.txt
                delete %show.txt
                e: try [write n [title: "Reminder" body: body tag: body]]
                write %shown.txt either error? e [rejoin [e/id " " e/arg2]] ["shown"]
                if not exists? %wait.txt [quit]
            ]
            heard: none
            n/awake: func [event] [heard: event true]
            wait [n 60]
            write %heard.txt mold reduce [to word! heard/type heard/data]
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
    }

    @AfterAll
    static void uninstallTheApp() throws Exception {
        forget("show.txt", "shown.txt", "heard.txt", "wait.txt");
        assertThat(new ProcessBuilder("rm", "-rf", INSTALLED.toString()).start().waitFor()).isZero();
    }

    private static Path theAppsStore() {
        return AnAlarmFiresThePackagedAppThroughLaunchdEndToEndTest.theAppsStore();
    }

    private static void forget(String... markers) throws IOException {
        for (String marker : markers) {
            Files.deleteIfExists(theAppsStore().resolve(marker));
        }
    }

    private static void open(String... how) throws Exception {
        List<String> command = new ArrayList<>(List.of("open", "-n"));
        command.addAll(List.of(how));
        command.add(INSTALLED.toString());
        assertThat(new ProcessBuilder(command).start().waitFor()).isZero();
    }

    private static String waitFor(String marker) throws IOException, InterruptedException {
        Path store = theAppsStore();
        Path written = store.resolve(marker);
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written) || Files.size(written) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the app wrote no " + marker + " within " + PATIENCE_SECONDS + " seconds")
                        .isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        return Files.readString(written, StandardCharsets.UTF_8);
    }

    private static String showAllowAndPressBanner(String body, String... how) throws Exception {
        try (DesktopBanners banners = new MacBanners()) {
            DesktopBanners.Watching banner = banners.watchFor(body);
            MacAccessibility.Pressing prompt = MacAccessibility.in(BANNERS)
                    .startPressingNamed(PROMPT_ANSWER, PROMPT_PATIENCE);
            Files.writeString(theAppsStore().resolve("show.txt"), body);
            open(how);
            String shown = waitFor("shown.txt");
            assertThat(banner.pressAndRead()).contains(TITLE, body);
            prompt.pressedIfShown();
            return shown;
        }
    }

    @Test
    @DisplayName("the packaged app's notification is shown once the user allows it, and a click on its banner is heard by the running app")
    void aClickReachesTheRunningApp() throws Exception {
        forget("shown.txt", "heard.txt");
        Files.writeString(theAppsStore().resolve("wait.txt"), "");
        String body = "Running " + UUID.randomUUID();

        assertThat(showAllowAndPressBanner(body, NO_WAITING)).isEqualTo("shown");

        assertThat(waitFor("heard.txt")).isEqualTo("""
                [active "%s"]""".formatted(body));
        forget("wait.txt");
    }

    @Test
    @DisplayName("a click on the banner of the packaged app after it quit starts it, and its script hears the click")
    void aClickStartsTheAppThatQuit() throws Exception {
        forget("shown.txt", "heard.txt", "wait.txt");
        String body = "Stopped " + UUID.randomUUID();

        assertThat(showAllowAndPressBanner(body, UNTIL_IT_QUITS)).isEqualTo("shown");

        assertThat(waitFor("heard.txt")).isEqualTo("""
                [active "%s"]""".formatted(body));
    }

    @Test
    @DisplayName("a notification the app shows while in front, just before it quits, is still shown, and a click on it starts the app")
    void aNotificationFromTheAppInFrontOutlivesIt() throws Exception {
        forget("shown.txt", "heard.txt", "wait.txt");
        String body = "In front " + UUID.randomUUID();

        assertThat(showAllowAndPressBanner(body, IN_FRONT_UNTIL_IT_QUITS)).isEqualTo("shown");

        assertThat(waitFor("heard.txt")).isEqualTo("""
                [active "%s"]""".formatted(body));
    }
}
