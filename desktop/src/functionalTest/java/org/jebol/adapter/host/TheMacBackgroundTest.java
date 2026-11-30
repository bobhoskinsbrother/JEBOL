package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TheMacBackgroundTest {

    private static final Clock NOW = Clock.fixed(
            LocalDateTime.of(2026, 11, 28, 10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    private static final Firing SYNC = new Firing(Firing.Kind.JOB, "sync",
            new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");
    private static final Firing WAKE = new Firing(Firing.Kind.ALARM, "wake",
            new Timing.At(Optional.empty(), LocalTime.of(7, 0)), "morning.reb");

    @TempDir
    Path folder;

    private final List<List<String>> launchctl = new ArrayList<>();
    private MacBackground background;

    @BeforeEach
    void startTheBackground() {
        background = new MacBackground(new LaunchdAgents("com.example.notes", Path.of("/Applications/Notes.app/Contents/MacOS/Notes")),
                folder.resolve("LaunchAgents"), folder.resolve("com.example.notes.scheduled"), launchctl::add,
                TrayPresence.none(), KeepAwake.none(), NOW);
    }

    @Test
    @DisplayName("a scheduled-job is a launchd agent written and loaded")
    void loadsAnAgent() {
        assertThat(background.schedule(SYNC)).isEqualTo(new Scheduled(SYNC, true));

        Path plist = folder.resolve("LaunchAgents/jebol.com.example.notes.sync.plist");
        assertThat(plist).content().contains("<key>StartInterval</key><integer>900</integer>");
        assertThat(launchctl).containsExactly(List.of("load", "-w", plist.toString()));
    }

    @Test
    @DisplayName("setting a name again unloads the agent before loading the new one")
    void replacesAnAgent() {
        background.schedule(SYNC);
        launchctl.clear();

        background.schedule(SYNC);

        Path plist = folder.resolve("LaunchAgents/jebol.com.example.notes.sync.plist");
        assertThat(launchctl).containsExactly(List.of("unload", plist.toString()), List.of("load", "-w", plist.toString()));
    }

    @Test
    @DisplayName("an alarm that fires before its time, as after signing in again its interval counts from the start, is set again for the seconds left and is not heard")
    void anEarlyAlarmIsSetAgain() {
        Firing soon = new Firing(Firing.Kind.ALARM, "soon", new Timing.In(10, Timing.Unit.MINUTES), "soon.reb");
        background.schedule(soon);
        MacBackground later = new MacBackground(
                new LaunchdAgents("com.example.notes", Path.of("/Applications/Notes.app/Contents/MacOS/Notes")),
                folder.resolve("LaunchAgents"), folder.resolve("com.example.notes.scheduled"), launchctl::add,
                TrayPresence.none(), KeepAwake.none(), Clock.offset(NOW, Duration.ofMinutes(4)));

        assertThat(later.rearmIfEarly(new Fired(Firing.Kind.ALARM, "soon"))).isTrue();
        assertThat(folder.resolve("LaunchAgents/jebol.com.example.notes.soon.plist")).content()
                .contains("<key>StartInterval</key><integer>360</integer>");
        assertThat(later.listScheduled()).extracting(Scheduled::firing).contains(soon);
    }

    @Test
    @DisplayName("an alarm that fires at its time, or a scheduled-job, is heard as it is")
    void anAlarmOnTimeIsHeard() {
        Firing soon = new Firing(Firing.Kind.ALARM, "soon", new Timing.In(10, Timing.Unit.MINUTES), "soon.reb");
        background.schedule(soon);
        background.schedule(SYNC);
        MacBackground later = new MacBackground(
                new LaunchdAgents("com.example.notes", Path.of("/Applications/Notes.app/Contents/MacOS/Notes")),
                folder.resolve("LaunchAgents"), folder.resolve("com.example.notes.scheduled"), launchctl::add,
                TrayPresence.none(), KeepAwake.none(), Clock.offset(NOW, Duration.ofMinutes(10)));

        assertThat(later.rearmIfEarly(new Fired(Firing.Kind.ALARM, "soon"))).isFalse();
        assertThat(later.rearmIfEarly(new Fired(Firing.Kind.JOB, "sync"))).isFalse();
    }

    @Test
    @DisplayName("an alarm that fires once still names its script once heard, though it is off the schedule")
    void aHeardOneOffAlarmNamesItsScript() {
        background.schedule(WAKE);
        Fired heard = new Fired(Firing.Kind.ALARM, "wake");

        background.hear(heard);

        assertThat(background.listScheduled()).isEmpty();
        assertThat(background.scriptOf(heard)).contains("morning.reb");
    }

    @Test
    @DisplayName("cancel unloads and removes the agent; an alarm that fires once is removed when it has fired")
    void cancels() {
        background.schedule(SYNC);
        background.schedule(WAKE);

        assertThat(background.cancel("sync")).isTrue();
        background.hear(new Fired(Firing.Kind.ALARM, "wake"));

        assertThat(background.listScheduled()).isEmpty();
        assertThat(folder.resolve("LaunchAgents/jebol.com.example.notes.sync.plist")).doesNotExist();
        assertThat(folder.resolve("LaunchAgents/jebol.com.example.notes.wake.plist")).doesNotExist();
    }
}
