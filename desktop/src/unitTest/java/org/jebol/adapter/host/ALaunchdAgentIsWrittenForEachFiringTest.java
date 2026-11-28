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
    @DisplayName("the agent starts the app's launcher, telling it which firing it is")
    void startsTheLauncher() {
        assertThat(AGENTS.plistFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("<key>Label</key><string>jebol.com.example.notes.wake</string>")
                .contains("<string>" + LAUNCHER + "</string>")
                .contains("<string>--fired</string><string>alarm</string><string>wake</string>");
    }

    @Test
    @DisplayName("a scheduled-job runs every interval, in seconds")
    void aJobRepeats() {
        Firing job = new Firing(Firing.Kind.JOB, "sync", new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");

        assertThat(AGENTS.plistFor(job, NOW)).contains("<key>StartInterval</key><integer>900</integer>");
    }

    @Test
    @DisplayName("an alarm at a time, on a date or in a while is a calendar interval naming its month, day, hour and minute")
    void anAlarmOnce() {
        assertThat(AGENTS.plistFor(alarm(new Timing.At(Optional.of(LocalDate.of(2026, 12, 1)), LocalTime.of(7, 30))), NOW))
                .contains("<key>StartCalendarInterval</key><dict>"
                        + "<key>Month</key><integer>12</integer><key>Day</key><integer>1</integer>"
                        + "<key>Hour</key><integer>7</integer><key>Minute</key><integer>30</integer></dict>");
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
