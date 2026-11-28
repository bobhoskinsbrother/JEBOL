package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TheWindowsBackgroundTest {

    private static final Clock NOW = Clock.fixed(
            LocalDateTime.of(2026, 11, 28, 10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    private static final Firing SYNC = new Firing(Firing.Kind.JOB, "sync",
            new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");
    private static final Firing WAKE = new Firing(Firing.Kind.ALARM, "wake",
            new Timing.At(Optional.empty(), LocalTime.of(7, 0)), "morning.reb");
    private static final Firing PILLS = new Firing(Firing.Kind.ALARM, "pills",
            new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30)), "pills.reb");

    @TempDir
    Path folder;

    private final List<List<String>> schtasks = new ArrayList<>();
    private final List<String> told = new ArrayList<>();
    private final List<String> taskXml = new ArrayList<>();
    private WindowsBackground background;

    @BeforeEach
    void startTheBackground() {
        background = new WindowsBackground(new ScheduledTasks("com.example.notes", Path.of("C:/Notes/Notes.exe")),
                folder, arguments -> {
                    schtasks.add(arguments);
                    int xml = arguments.indexOf("/XML");
                    if (xml >= 0) {
                        taskXml.add(readUtf16(Path.of(arguments.get(xml + 1))));
                    }
                }, new TrayPresence() {

                    @Override
                    public void show(String purpose) {
                        told.add("tray: " + purpose);
                    }

                    @Override
                    public void hide() {
                        told.add("tray hidden");
                    }
                }, new KeepAwake() {

                    @Override
                    public void hold() {
                        told.add("awake");
                    }

                    @Override
                    public void release() {
                        told.add("may sleep");
                    }
                }, NOW);
    }

    private static String readUtf16(Path file) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_16);
        } catch (IOException unread) {
            throw new UncheckedIOException(unread);
        }
    }

    @Test
    @DisplayName("a scheduled-job is a task created from its XML, replacing one of the same name")
    void schedulesATask() {
        assertThat(background.schedule(SYNC)).isEqualTo(new Scheduled(SYNC, true));

        assertThat(schtasks).hasSize(1);
        assertThat(schtasks.getFirst()).containsSubsequence("/Create", "/TN", "\\JEBOL\\com.example.notes\\sync")
                .contains("/F");
        assertThat(taskXml.getFirst()).contains("<Interval>PT15M</Interval>");
    }

    @Test
    @DisplayName("what is scheduled is read back after the app restarts, and cancel deletes the task")
    void listsAndCancels() {
        background.schedule(SYNC);
        background.schedule(PILLS);
        schtasks.clear();

        WindowsBackground restarted = new WindowsBackground(new ScheduledTasks("com.example.notes",
                Path.of("C:/Notes/Notes.exe")), folder, schtasks::add, TrayPresence.none(), KeepAwake.none(), NOW);
        assertThat(restarted.listScheduled()).containsExactly(new Scheduled(SYNC, true), new Scheduled(PILLS, true));

        assertThat(restarted.cancel("sync")).isTrue();
        assertThat(restarted.cancel("sync")).isFalse();
        assertThat(schtasks).containsExactly(List.of("/Delete", "/TN", "\\JEBOL\\com.example.notes\\sync", "/F"));
    }

    @Test
    @DisplayName("an alarm that fires once is removed when it has fired; one that repeats stays")
    void aOneOffAlarmIsRemovedOnceFired() {
        background.schedule(WAKE);
        background.schedule(PILLS);

        background.hear(new Fired(Firing.Kind.ALARM, "wake"));
        background.hear(new Fired(Firing.Kind.ALARM, "pills"));

        assertThat(background.listScheduled()).containsExactly(new Scheduled(PILLS, true));
        assertThat(background.takeFired()).contains(new Fired(Firing.Kind.ALARM, "wake"));
    }

    @Test
    @DisplayName("foreground-service shows the notification-area icon and keeps the computer awake, until stopped")
    void foregroundServiceKeepsItAwake() {
        background.keepRunning("Syncing your notes");
        background.stopKeepingRunning();

        assertThat(told).containsExactly("tray: Syncing your notes", "awake", "tray hidden", "may sleep");
    }
}
