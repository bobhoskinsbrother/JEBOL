package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AScheduledTaskIsWrittenForEachFiringTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 28, 10, 0);
    private static final String ANAS_SID = "S-1-5-21-1004336348-1177238915-682003330-1001";
    private static final ScheduledTasks TASKS = new ScheduledTasks("com.example.notes",
            Path.of("C:/Users/ana/AppData/Local/Notes/Notes.exe"), Optional.of(ANAS_SID));

    private static Firing alarm(Timing timing) {
        return new Firing(Firing.Kind.ALARM, "wake", timing, "morning.reb");
    }

    @Test
    @DisplayName("each firing's task sits in a folder named for the app's identity")
    void namedForTheIdentity() {
        assertThat(TASKS.taskName("sync")).isEqualTo("\\JEBOL\\com.example.notes\\sync");
    }

    @Test
    @DisplayName("the task starts the app's launcher, telling it which firing it is")
    void theTaskStartsTheLauncher() {
        assertThat(TASKS.taskXmlFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("<Command>C:\\Users\\ana\\AppData\\Local\\Notes\\Notes.exe</Command>")
                .contains("<Arguments>--fired alarm wake</Arguments>");
    }

    @Test
    @DisplayName("an ampersand or angle bracket in the app's path or the firing's name is written as XML text")
    void writesPathsAndNamesAsXmlText() {
        ScheduledTasks tasks = new ScheduledTasks("com.example.notes", Path.of("C:/Users/Tom & Jerry/Notes.exe"),
                Optional.empty());
        Firing named = new Firing(Firing.Kind.ALARM, "tea&<>", new Timing.In(2, Timing.Unit.HOURS), "tea.reb");

        assertThat(tasks.taskXmlFor(named, NOW))
                .contains("<Description>com.example.notes: tea&amp;&lt;&gt;</Description>")
                .contains("<Command>C:\\Users\\Tom &amp; Jerry\\Notes.exe</Command>")
                .contains("<Arguments>--fired alarm tea&amp;&lt;&gt;</Arguments>");
    }

    @Test
    @DisplayName("the user who sets a firing may delete its task, so a one-off set by an elevated app can still remove itself when it fires")
    void theUserMayDeleteTheTask() {
        assertThat(TASKS.taskXmlFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("<RegistrationInfo><SecurityDescriptor>D:(A;;FA;;;" + ANAS_SID
                        + ")</SecurityDescriptor><Description>");
    }

    @Test
    @DisplayName("with no user known, a task takes the security Task Scheduler gives it")
    void noUserNoSecurityDescriptor() {
        ScheduledTasks tasks = new ScheduledTasks("com.example.notes", Path.of("C:/Notes/Notes.exe"), Optional.empty());

        assertThat(tasks.taskXmlFor(alarm(new Timing.In(2, Timing.Unit.HOURS)), NOW))
                .contains("<RegistrationInfo><Description>")
                .doesNotContain("SecurityDescriptor");
    }

    @Test
    @DisplayName("a scheduled-job repeats its interval from one interval after it is set, and runs late rather than not at all")
    void aJobRepeats() {
        Firing job = new Firing(Firing.Kind.JOB, "sync", new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");

        assertThat(TASKS.taskXmlFor(job, NOW))
                .contains("<StartBoundary>2026-11-28T10:15:00</StartBoundary>")
                .contains("<Interval>PT15M</Interval>")
                .contains("<StartWhenAvailable>true</StartWhenAvailable>")
                .doesNotContain("<WakeToRun>true</WakeToRun>");
    }

    @Test
    @DisplayName("an alarm at a time, on a date or in a while is one time trigger that wakes the computer")
    void anAlarmOnce() {
        assertThat(TASKS.taskXmlFor(alarm(new Timing.At(Optional.empty(), LocalTime.of(7, 0))), NOW))
                .contains("<TimeTrigger>")
                .contains("<StartBoundary>2026-11-29T07:00:00</StartBoundary>")
                .contains("<WakeToRun>true</WakeToRun>")
                .doesNotContain("<Repetition>");
    }

    @Test
    @DisplayName("an alarm every day repeats on the calendar")
    void anAlarmEveryDay() {
        assertThat(TASKS.taskXmlFor(alarm(new Timing.EveryDayAt(Optional.empty(), LocalTime.of(8, 30))), NOW))
                .contains("<CalendarTrigger>")
                .contains("<StartBoundary>2026-11-29T08:30:00</StartBoundary>")
                .contains("<ScheduleByDay><DaysInterval>1</DaysInterval></ScheduleByDay>");
    }

    @Test
    @DisplayName("an alarm every weekday repeats on that day each week")
    void anAlarmEveryWeekday() {
        assertThat(TASKS.taskXmlFor(alarm(new Timing.EveryDayAt(Optional.of(DayOfWeek.MONDAY), LocalTime.of(7, 0))), NOW))
                .contains("<ScheduleByWeek><WeeksInterval>1</WeeksInterval><DaysOfWeek><Monday/></DaysOfWeek></ScheduleByWeek>");
    }

    @Test
    @DisplayName("a task runs whether or not the computer is on battery")
    void runsOnBattery() {
        assertThat(TASKS.taskXmlFor(alarm(new Timing.In(1, Timing.Unit.HOURS)), NOW))
                .contains("<DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>")
                .contains("<StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>");
    }
}
