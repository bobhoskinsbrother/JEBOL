package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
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
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "an alarm on Windows is a Task Scheduler task")
class AnAlarmFiresThroughTaskSchedulerTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final char QUOTE = '"';

    @TempDir
    Path folder;

    private WindowsBackground background;

    @AfterEach
    void leaveNoTask() {
        if (background != null) {
            background.listScheduled().forEach(scheduled -> background.cancel(scheduled.firing().name()));
        }
    }

    private static void schtasks(List<String> arguments) {
        List<String> command = new ArrayList<>(List.of("schtasks"));
        command.addAll(arguments);
        try {
            Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
            String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + said).isZero();
        } catch (IOException | InterruptedException unrun) {
            throw new IllegalStateException(unrun);
        }
    }

    @Test
    @DisplayName("an alarm set as a task starts the launcher at its time, telling it which alarm fired")
    void anAlarmStartsTheLauncher() throws Exception {
        Path launcher = folder.resolve("launcher.bat");
        Path heard = folder.resolve("heard.txt");
        Files.writeString(launcher, "@echo %* > " + QUOTE + heard + QUOTE + "\r\n");
        background = new WindowsBackground(new ScheduledTasks("org.jebol.test.alarm", launcher), folder,
                AnAlarmFiresThroughTaskSchedulerTest::schtasks, TrayPresence.none(), KeepAwake.none(),
                Clock.systemDefaultZone());

        background.schedule(new Firing(Firing.Kind.ALARM, "soon", new Timing.In(10, Timing.Unit.SECONDS), "soon.reb"));

        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            folder.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(heard) || Files.size(heard) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the task did not start the launcher within " + PATIENCE_SECONDS + " seconds")
                        .isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
        assertThat(Files.readString(heard)).contains("--fired alarm soon");
    }
}
