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
