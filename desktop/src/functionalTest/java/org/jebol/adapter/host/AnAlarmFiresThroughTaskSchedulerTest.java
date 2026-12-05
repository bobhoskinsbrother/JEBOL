package org.jebol.adapter.host;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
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
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "an alarm on Windows is a Task Scheduler task")
class AnAlarmFiresThroughTaskSchedulerTest {

    private static final long PATIENCE_SECONDS = 120;
    private static final char QUOTE = '"';
    private static final String IDENTITY = "org.jebol.test.alarm";

    @TempDir
    Path folder;

    private WindowsBackground background;

    @AfterEach
    void leaveNoTask() throws IOException, InterruptedException {
        if (background == null) {
            return;
        }
        ScheduledTasks named = new ScheduledTasks(IDENTITY, folder, Optional.empty());
        for (Scheduled scheduled : background.listScheduled()) {
            if (isRegistered(named.taskName(scheduled.firing().name()))) {
                background.cancel(scheduled.firing().name());
            }
        }
    }

    private static void schtasks(List<String> arguments) {
        List<String> command = new ArrayList<>(List.of("schtasks"));
        command.addAll(arguments);
        try {
            Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
            String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (running.waitFor() != 0) {
                throw new BackgroundPort.Unreachable(String.join(" ", command) + " failed: " + said);
            }
        } catch (IOException | InterruptedException unrun) {
            throw new IllegalStateException(unrun);
        }
    }

    private static boolean isRegistered(String taskName) throws IOException, InterruptedException {
        Process querying = new ProcessBuilder("schtasks", "/Query", "/TN", taskName)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        return querying.waitFor() == 0;
    }

    private WindowsBackground backgroundStarting(Path launcher) {
        return backgroundStarting(launcher, WindowsAccount.currentUserSid());
    }

    private WindowsBackground backgroundStarting(Path launcher, Optional<String> userSid) {
        return new WindowsBackground(new ScheduledTasks(IDENTITY, launcher, userSid), folder,
                AnAlarmFiresThroughTaskSchedulerTest::schtasks, TrayPresence.none(), KeepAwake.none(),
                Clock.systemDefaultZone());
    }

    private void awaitWritten(Path written) throws IOException, InterruptedException {
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            folder.register(watching, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
            while (!Files.exists(written) || Files.size(written) == 0) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                assertThat(changed).as("the task did not write " + written.getFileName() + " within "
                        + PATIENCE_SECONDS + " seconds").isNotNull();
                changed.pollEvents();
                changed.reset();
            }
        }
    }

    @Test
    @DisplayName("an alarm set as a task starts the launcher at its time, telling it which alarm fired")
    void anAlarmStartsTheLauncher() throws Exception {
        Path launcher = folder.resolve("launcher.bat");
        Path heard = folder.resolve("heard.txt");
        Files.writeString(launcher, "@echo %* > " + QUOTE + heard + QUOTE + "\r\n");
        background = backgroundStarting(launcher);

        background.schedule(new Firing(Firing.Kind.ALARM, "soon", new Timing.In(10, Timing.Unit.SECONDS), "soon.reb"));

        awaitWritten(heard);
        assertThat(Files.readString(heard)).contains("--fired alarm soon");
    }

    @Test
    @DisplayName("the app an alarm starts may delete the alarm's task, though it runs without the elevation of the app that set it")
    void theFiredAppDeletesItsOwnTask() throws Exception {
        assertFiredAppDeletesTaskSetBy(backgroundStarting(folder.resolve("launcher.bat")));
    }

    @Test
    @DisplayName("an alarm set again over a task an older app registered takes the user's security, not the older task's")
    void anAlarmSetAgainReplacesOlderTasksSecurity() throws Exception {
        Path launcher = folder.resolve("launcher.bat");
        Files.writeString(launcher, "@exit\r\n");
        backgroundStarting(launcher, Optional.empty())
                .schedule(new Firing(Firing.Kind.ALARM, "once", new Timing.In(1, Timing.Unit.HOURS), "once.reb"));

        assertFiredAppDeletesTaskSetBy(backgroundStarting(launcher));
    }

    private void assertFiredAppDeletesTaskSetBy(WindowsBackground setting) throws Exception {
        String taskName = new ScheduledTasks(IDENTITY, folder, Optional.empty()).taskName("once");
        Path launcher = folder.resolve("launcher.bat");
        Path deleting = folder.resolve("deleting.txt");
        Path deleted = folder.resolve("deleted.txt");
        Files.writeString(launcher, "@schtasks /Delete /TN " + QUOTE + taskName + QUOTE + " /F > " + QUOTE + deleting
                + QUOTE + " 2>&1\r\n@move " + QUOTE + deleting + QUOTE + " " + QUOTE + deleted + QUOTE + " > nul\r\n");
        background = setting;

        background.schedule(new Firing(Firing.Kind.ALARM, "once", new Timing.In(10, Timing.Unit.SECONDS), "once.reb"));

        awaitWritten(deleted);
        assertThat(Files.readString(deleted)).contains("SUCCESS");
        assertThat(isRegistered(taskName)).isFalse();
    }
}
