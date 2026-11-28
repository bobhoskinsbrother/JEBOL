package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ASystemdTimerIsWrittenForEachFiringTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 28, 10, 0);
    private static final Path LAUNCHER = Path.of("/opt/com.example.notes/bin/notes");
    private static final SystemdTimers TIMERS = new SystemdTimers("com.example.notes", LAUNCHER);

    private static Firing alarm(Timing timing) {
        return new Firing(Firing.Kind.ALARM, "wake", timing, "morning.reb");
    }

    @Test
    @DisplayName("each firing's units are named for the app's identity and the firing's name")
    void namedForTheIdentity() {
        assertThat(TIMERS.unitName("sync")).isEqualTo("jebol-com.example.notes-sync");
    }

    @Test
    @DisplayName("the service starts the app's launcher, telling it which firing it is")
    void theServiceStartsTheLauncher() {
        assertThat(TIMERS.serviceFor(alarm(new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30)))))
                .contains("Type=oneshot")
                .contains("""
                        ExecStart="%s" --fired alarm wake""".formatted(LAUNCHER));
    }

    @Test
    @DisplayName("a scheduled-job's timer repeats the interval from when it was set and from each run")
    void aJobRepeats() {
        Firing job = new Firing(Firing.Kind.JOB, "sync", new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");

        assertThat(TIMERS.timerFor(job, NOW))
                .contains("OnActiveSec=15min")
                .contains("OnUnitActiveSec=15min")
                .contains("WantedBy=timers.target")
                .doesNotContain("OnCalendar");
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"SECONDS, 30s", "MINUTES, 30min", "HOURS, 30h", "DAYS, 30d", "WEEKS, 30w"})
    @DisplayName("writes each unit as systemd spells it")
    void writesEachUnit(Timing.Unit unit, String spelled) {
        Firing job = new Firing(Firing.Kind.JOB, "sync", new Timing.Every(30, unit), "sync.reb");

        assertThat(TIMERS.timerFor(job, NOW)).contains("OnUnitActiveSec=" + spelled);
    }

    @Test
    @DisplayName("an alarm at a time is the next time it comes round, today or tomorrow, once")
    void anAlarmAtATimeIsTheNextOne() {
        assertThat(TIMERS.timerFor(alarm(new Timing.At(Optional.empty(), LocalTime.of(7, 0))), NOW))
                .contains("OnCalendar=2026-11-29 07:00:00");
        assertThat(TIMERS.timerFor(alarm(new Timing.At(Optional.empty(), LocalTime.of(11, 0))), NOW))
                .contains("OnCalendar=2026-11-28 11:00:00");
    }

    @Test
    @DisplayName("an alarm on a date is that date")
    void anAlarmOnADate() {
        assertThat(TIMERS.timerFor(alarm(new Timing.At(Optional.of(LocalDate.of(2026, 12, 1)),
                LocalTime.of(7, 30))), NOW)).contains("OnCalendar=2026-12-01 07:30:00");
    }

    @Test
    @DisplayName("an alarm in a while is counted from now")
    void anAlarmInAWhile() {
        assertThat(TIMERS.timerFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("OnCalendar=2026-11-28 12:00:00");
    }

    @Test
    @DisplayName("an alarm every day, or every weekday, repeats on the calendar")
    void anAlarmRepeatsOnTheCalendar() {
        assertThat(TIMERS.timerFor(alarm(new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30))), NOW))
                .contains("OnCalendar=*-*-* 08:30:00");
        assertThat(TIMERS.timerFor(alarm(new Timing.EveryDayAt(Optional.of(DayOfWeek.MONDAY),
                LocalTime.of(7, 0))), NOW)).contains("OnCalendar=Mon *-*-* 07:00:00");
    }

    @Test
    @DisplayName("an alarm is exact to the second, where systemd's default is a minute")
    void anAlarmIsExact() {
        assertThat(TIMERS.timerFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW)).contains("AccuracySec=1s");
    }
}
