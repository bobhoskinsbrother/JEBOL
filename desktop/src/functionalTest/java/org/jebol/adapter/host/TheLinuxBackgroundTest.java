package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "the Linux background is systemd's user timers")
class TheLinuxBackgroundTest {

    private static final String IDENTITY = "com.example.notes";
    private static final Clock NOW = Clock.fixed(
            LocalDateTime.of(2026, 11, 28, 10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    private static final Firing SYNC = new Firing(Firing.Kind.JOB, "sync",
            new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");
    private static final Firing WAKE = new Firing(Firing.Kind.ALARM, "wake",
            new Timing.At(Optional.empty(), LocalTime.of(7, 0)), "morning.reb");
    private static final Firing PILLS = new Firing(Firing.Kind.ALARM, "pills",
            new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30)), "pills.reb");

    @TempDir
    Path units;

    private final List<List<String>> systemctl = new ArrayList<>();
    private final List<String> tray = new ArrayList<>();
    private LinuxBackground background;

    @BeforeEach
    void startTheBackground() {
        background = new LinuxBackground(new SystemdTimers(IDENTITY, Path.of("/opt/notes/bin/notes")), units,
                systemctl::add, new TrayPresence() {

                    @Override
                    public void show(String purpose) {
                        tray.add("show: " + purpose);
                    }

                    @Override
                    public void hide() {
                        tray.add("hide");
                    }
                }, NOW);
    }

    @Test
    @DisplayName("a scheduled-job writes its timer and service and starts the timer")
    void schedulesAJob() {
        Scheduled scheduled = background.schedule(SYNC);

        assertThat(scheduled).isEqualTo(new Scheduled(SYNC, true));
        assertThat(units.resolve("jebol-com.example.notes-sync.timer")).exists();
        assertThat(units.resolve("jebol-com.example.notes-sync.service")).exists();
        assertThat(systemctl).containsExactly(
                List.of("daemon-reload"),
                List.of("enable", "jebol-com.example.notes-sync.timer"),
                List.of("restart", "jebol-com.example.notes-sync.timer"));
    }

    @Test
    @DisplayName("what is scheduled is read back from the timers, after the app restarts as well")
    void listsWhatIsScheduled() {
        background.schedule(SYNC);
        background.schedule(PILLS);

        LinuxBackground restarted = new LinuxBackground(new SystemdTimers(IDENTITY, Path.of("/opt/notes/bin/notes")),
                units, systemctl::add, TrayPresence.none(), NOW);

        assertThat(restarted.listScheduled()).containsExactly(
                new Scheduled(PILLS, true), new Scheduled(SYNC, true));
    }

    @Test
    @DisplayName("cancel stops and removes a timer, and answers false for one that is not there")
    void cancels() {
        background.schedule(SYNC);
        systemctl.clear();

        assertThat(background.cancel("sync")).isTrue();
        assertThat(background.cancel("sync")).isFalse();
        assertThat(units.resolve("jebol-com.example.notes-sync.timer")).doesNotExist();
        assertThat(systemctl).containsExactly(
                List.of("disable", "--now", "jebol-com.example.notes-sync.timer"),
                List.of("daemon-reload"));
    }

    @Test
    @DisplayName("a firing heard is taken by the script, once")
    void aFiringIsTakenOnce() {
        background.hear(new Fired(Firing.Kind.JOB, "sync"));

        assertThat(background.takeFired()).contains(new Fired(Firing.Kind.JOB, "sync"));
        assertThat(background.takeFired()).isEmpty();
    }

    @Test
    @DisplayName("an alarm that fires once is removed when it has fired; one that repeats stays")
    void aOneOffAlarmIsRemovedOnceFired() {
        background.schedule(WAKE);
        background.schedule(PILLS);

        background.hear(new Fired(Firing.Kind.ALARM, "wake"));
        background.hear(new Fired(Firing.Kind.ALARM, "pills"));

        assertThat(background.listScheduled()).containsExactly(new Scheduled(PILLS, true));
    }

    @Test
    @DisplayName("an alarm that fires once still names its script once heard, though its timer is gone")
    void aHeardOneOffAlarmNamesItsScript() {
        background.schedule(WAKE);
        Fired heard = new Fired(Firing.Kind.ALARM, "wake");

        background.hear(heard);

        assertThat(background.listScheduled()).isEmpty();
        assertThat(background.scriptOf(heard)).contains(WAKE.script());
    }

    @Test
    @DisplayName("a desktop app does not keep waiting for its firings, since its timers start it again; a service does")
    void onlyAServiceWaitsForFirings() {
        background.schedule(SYNC);
        LinuxBackground service = new LinuxBackground(new SystemdTimers(IDENTITY, Path.of("/opt/notes/bin/notes")),
                units, systemctl::add, TrayPresence.none(), NOW, true);

        assertThat(background.canStillFire()).isFalse();
        assertThat(service.canStillFire()).isTrue();
    }

    @Test
    @DisplayName("foreground-service shows the app in the tray with its purpose, and hides it when stopped")
    void foregroundServiceShowsTheTray() {
        background.keepRunning("Syncing your notes");
        background.stopKeepingRunning();

        assertThat(tray).containsExactly("show: Syncing your notes", "hide");
    }
}
