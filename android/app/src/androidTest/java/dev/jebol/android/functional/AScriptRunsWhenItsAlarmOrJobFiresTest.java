package dev.jebol.android.functional;

import android.app.UiAutomation;
import android.content.Context;
import android.os.ParcelFileDescriptor;

import androidx.test.platform.app.InstrumentationRegistry;

import dev.jebol.adapter.android.AndroidBackground;
import dev.jebol.adapter.android.AndroidHost;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.Timing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
class AScriptRunsWhenItsAlarmOrJobFiresTest {

    private static final long PATIENCE_SECONDS = 120;

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
    private final Path store = AndroidHost.storeFolder(context);
    private AndroidBackground background;

    @BeforeEach
    void writeTheScripts() throws IOException {
        Files.createDirectories(store);
        Files.deleteIfExists(store.resolve("ran.txt"));
        Files.write(store.resolve("fired.reb"), """
                REBOL []
                write %ran.txt "the script ran"
                """.getBytes(StandardCharsets.UTF_8));
        Files.write(store.resolve("lists-scheduled.reb"), """
                REBOL []
                write %ran.txt mold scheduled
                """.getBytes(StandardCharsets.UTF_8));
        background = AndroidBackground.of(context);
    }

    @AfterEach
    void leaveNothingSetAndWakeTheDevice() throws IOException {
        background.listScheduled().forEach(scheduled -> background.cancel(scheduled.firing().name()));
        shell("dumpsys deviceidle unforce");
        Files.deleteIfExists(store.resolve("fired.reb"));
        Files.deleteIfExists(store.resolve("lists-scheduled.reb"));
        Files.deleteIfExists(store.resolve("ran.txt"));
    }

    private String shell(String command) throws IOException {
        try (ParcelFileDescriptor answered = automation.executeShellCommand(command);
             FileInputStream read = new FileInputStream(answered.getFileDescriptor())) {
            return new String(read.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void waitForTheScriptToRun() throws IOException, InterruptedException {
        Path written = store.resolve("ran.txt");
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            store.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written) || Files.size(written) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the script did not run within " + PATIENCE_SECONDS + " seconds").isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
    }

    @Test
    @DisplayName("an alarm fires in Doze, with no app on screen, and runs its script without a window")
    void anAlarmFiresInDoze() throws Exception {
        background.schedule(new Firing(Firing.Kind.ALARM, "soon", new Timing.In(10, Timing.Unit.SECONDS), "fired.reb"));
        shell("dumpsys deviceidle force-idle");

        waitForTheScriptToRun();

        assertThat(store.resolve("ran.txt")).hasContent("the script ran");
        assertThat(background.listScheduled()).isEmpty();
    }

    @Test
    @DisplayName("an alarm that fires once is off the schedule before its script runs, as on the desktop")
    void aOneOffAlarmIsForgottenBeforeItsScriptRuns() throws Exception {
        background.schedule(new Firing(Firing.Kind.ALARM, "once", new Timing.In(10, Timing.Unit.SECONDS),
                "lists-scheduled.reb"));
        shell("dumpsys deviceidle force-idle");

        waitForTheScriptToRun();

        assertThat(store.resolve("ran.txt")).hasContent("[]");
    }

    @Test
    @DisplayName("a scheduled-job Android runs, runs its script without a window")
    void aJobRunsItsScript() throws Exception {
        background.schedule(new Firing(Firing.Kind.JOB, "sync", new Timing.Every(15, Timing.Unit.MINUTES), "fired.reb"));

        shell("cmd jobscheduler run -f " + context.getPackageName() + " " + AndroidBackground.jobIdFor("sync"));
        waitForTheScriptToRun();

        assertThat(store.resolve("ran.txt")).hasContent("the script ran");
        assertThat(background.listScheduled()).extracting(scheduled -> scheduled.firing().name()).containsExactly("sync");
    }
}
