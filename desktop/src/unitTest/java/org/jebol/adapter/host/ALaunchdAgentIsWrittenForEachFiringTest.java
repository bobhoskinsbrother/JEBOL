package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ALaunchdAgentIsWrittenForEachFiringTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 28, 10, 0);
    private static final Path LAUNCHER = Path.of("/Applications/Notes.app/Contents/MacOS/Notes");
    private static final Path BUNDLE = Path.of("/Applications/Notes.app");
    private static final LaunchdAgents AGENTS = new LaunchdAgents("com.example.notes", LAUNCHER);

    private static Firing alarm(Timing timing) {
        return new Firing(Firing.Kind.ALARM, "wake", timing, "morning.reb");
    }

    @Test
    @DisplayName("each firing's agent is labelled for the app's identity and the firing's name")
    void labelledForTheIdentity() {
        assertThat(AGENTS.label("sync")).isEqualTo("jebol.com.example.notes.sync");
    }

    @Test
    @DisplayName("the agent asks macOS to open the app, telling it which firing it is, so the app is not the agent's job, which cancelling the alarm stops")
    void opensTheApp() {
        assertThat(AGENTS.plistFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("<key>Label</key><string>jebol.com.example.notes.wake</string>")
                .contains("<key>ProgramArguments</key><array><string>/usr/bin/open</string><string>-n</string>"
                        + "<string>" + BUNDLE + "</string><string>--args</string>"
                        + "<string>--fired</string><string>alarm</string><string>wake</string></array>");
    }

    @Test
    @DisplayName("a launcher that is not in an .app is started itself")
    void startsALauncherOutsideAnApp() {
        Path outsideAnApp = Path.of("/opt/notes/bin/notes");
        LaunchdAgents bare = new LaunchdAgents("com.example.notes", outsideAnApp);

        assertThat(bare.plistFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("<key>ProgramArguments</key><array><string>" + outsideAnApp + "</string>"
                        + "<string>--fired</string><string>alarm</string><string>wake</string></array>");
    }

    @Test
    @DisplayName("an ampersand or angle bracket in the app's path or the firing's name is written as XML text")
    void writesPathsAndNamesAsXmlText() {
        Path launcher = Path.of("/Applications/Tom & Jerry.app/Contents/MacOS/Tom & Jerry");
        LaunchdAgents agents = new LaunchdAgents("com.example.notes", launcher);
        Firing named = new Firing(Firing.Kind.ALARM, "tea&<>", new Timing.In(2, Timing.Unit.HOURS), "tea.reb");

        assertThat(agents.plistFor(named, NOW))
                .contains("<key>Label</key><string>jebol.com.example.notes.tea&amp;&lt;&gt;</string>")
                .contains("Tom &amp; Jerry.app</string>")
                .contains("<string>tea&amp;&lt;&gt;</string>")
                .doesNotContain("Tom & Jerry");
        assertThat(new LaunchdAgents("com.example.notes", Path.of("/opt/Tom & Jerry/notes")).plistFor(named, NOW))
                .contains("Tom &amp; Jerry")
                .doesNotContain("Tom & Jerry");
    }

    @Test
    @DisplayName("a scheduled-job runs every interval, in seconds")
    void aJobRepeats() {
        Firing job = new Firing(Firing.Kind.JOB, "sync", new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");

        assertThat(AGENTS.plistFor(job, NOW)).contains("<key>StartInterval</key><integer>900</integer>");
    }

    @Test
    @DisplayName("an alarm at a time, on a date or in a while starts after exactly the seconds until it, since launchd's calendar never fires the minute it is loaded in")
    void anAlarmOnceCountsItsSeconds() {
        assertThat(AGENTS.plistFor(alarm(new Timing.In(5, Timing.Unit.SECONDS)), NOW))
                .contains("<key>StartInterval</key><integer>5</integer>")
                .doesNotContain("StartCalendarInterval");
        assertThat(AGENTS.plistFor(alarm(new Timing.At(Optional.of(LocalDate.of(2026, 12, 1)), LocalTime.of(7, 30))), NOW))
                .contains("<key>StartInterval</key><integer>250200</integer>");
    }

    @Test
    @DisplayName("an alarm whose time is given counts the seconds from now to that time")
    void anAlarmCountsToItsDueTime() {
        assertThat(AGENTS.plistFiringAt(alarm(new Timing.In(5, Timing.Unit.MINUTES)), NOW, NOW.plusSeconds(42)))
                .contains("<key>StartInterval</key><integer>42</integer>");
        assertThat(AGENTS.plistFiringAt(alarm(new Timing.In(5, Timing.Unit.MINUTES)), NOW, NOW.minusSeconds(3)))
                .contains("<key>StartInterval</key><integer>1</integer>");
    }

    @Test
    @DisplayName("an alarm every day names only its hour and minute; every weekday adds the day of the week")
    void anAlarmRepeats() {
        assertThat(AGENTS.plistFor(alarm(new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30))), NOW))
                .contains("<key>StartCalendarInterval</key><dict>"
                        + "<key>Hour</key><integer>8</integer><key>Minute</key><integer>30</integer></dict>");
        assertThat(AGENTS.plistFor(alarm(new Timing.EveryDayAt(Optional.of(DayOfWeek.MONDAY), LocalTime.of(7, 0))), NOW))
                .contains("<key>Weekday</key><integer>1</integer>");
    }
}
