package org.jebol.adapter.host;

import org.jebol.adapter.host.WakeScheduler.Repeat;
import org.jebol.application.Firings;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WokenBackgroundTest {

    private static final LocalDateTime NINE = LocalDateTime.of(2026, 12, 18, 9, 0);

    @TempDir
    Path folder;

    private final Firings firings = new Firings();
    private final ARecordingScheduler scheduler = new ARecordingScheduler(true);
    private LocalDateTime now = NINE;

    private static class ARecordingScheduler implements WakeScheduler {

        private final List<String> asked = new ArrayList<>();
        private final boolean canKeepRunning;

        private ARecordingScheduler(boolean canKeepRunning) {
            this.canKeepRunning = canKeepRunning;
        }

        @Override
        public void wakeAt(LocalDateTime earliest) {
            asked.add("wake at " + earliest);
        }

        @Override
        public void stopWaking() {
            asked.add("stop waking");
        }

        @Override
        public void scheduleNotification(String name, LocalDateTime first, Repeat repeat) {
            asked.add("notify " + name + " at " + first + " " + repeat);
        }

        @Override
        public void cancelNotification(String name) {
            asked.add("cancel notification " + name);
        }

        @Override
        public boolean keepRunning(String purpose) {
            asked.add("keep running: " + purpose);
            return canKeepRunning;
        }

        @Override
        public void stopKeepingRunning() {
            asked.add("stop keeping running");
        }
    }

    private WokenBackground background() {
        return background(scheduler);
    }

    private WokenBackground background(WakeScheduler using) {
        return new WokenBackground(folder, firings, using, () -> now);
    }

    private static Firing job(String name, int minutes) {
        return new Firing(Firing.Kind.JOB, name, new Timing.Every(minutes, Timing.Unit.MINUTES), name + ".reb");
    }

    private static Firing alarm(String name, Timing timing) {
        return new Firing(Firing.Kind.ALARM, name, timing, name + ".reb");
    }

    @Nested
    @DisplayName("a scheduled-job")
    class AJob {

        @Test
        @DisplayName("asks the system to wake the app when it is next due, and says the time is the system's to choose")
        void wakesWhenDue() {
            Scheduled scheduled = background().schedule(job("sync", 30));

            assertThat(scheduled.isExact()).isFalse();
            assertThat(scheduler.asked).containsExactly("wake at 2026-12-18T09:30");
        }

        @Test
        @DisplayName("with several, asks to wake for the soonest")
        void wakesForTheSoonest() {
            WokenBackground background = background();
            background.schedule(job("daily", 24 * 60));
            background.schedule(job("often", 20));

            assertThat(scheduler.asked).endsWith("wake at 2026-12-18T09:20");
        }

        @Test
        @DisplayName("when the system wakes the app, fires only the jobs that are due, and asks to wake again for the next")
        void firesWhatIsDue() {
            WokenBackground background = background();
            background.schedule(job("daily", 24 * 60));
            background.schedule(job("often", 20));
            now = NINE.plusMinutes(25);

            List<Fired> fired = background.fireDueJobs();

            assertThat(fired).containsExactly(new Fired(Firing.Kind.JOB, "often"));
            assertThat(scheduler.asked).endsWith("wake at 2026-12-18T09:45");
        }

        @Test
        @DisplayName("woken early, fires nothing and asks for the same wake again")
        void wokenEarlyFiresNothing() {
            WokenBackground background = background();
            background.schedule(job("often", 20));
            now = NINE.plusMinutes(5);

            assertThat(background.fireDueJobs()).isEmpty();
            assertThat(scheduler.asked).endsWith("wake at 2026-12-18T09:20");
        }

        @Test
        @DisplayName("remembers when each job last fired across a restart of the app")
        void remembersAcrossARestart() {
            background().schedule(job("often", 20));
            now = NINE.plusMinutes(25);
            background().fireDueJobs();
            now = NINE.plusMinutes(30);

            assertThat(background().fireDueJobs()).isEmpty();
        }

        @Test
        @DisplayName("cancelling the last job stops the system waking the app")
        void cancellingTheLastStopsWaking() {
            WokenBackground background = background();
            background.schedule(job("often", 20));

            assertThat(background.cancel("often")).isTrue();
            assertThat(scheduler.asked).endsWith("stop waking");
        }
    }

    @Nested
    @DisplayName("an alarm")
    class AnAlarm {

        @Test
        @DisplayName("is a notification at its time, and says it waits on the user")
        void isANotification() {
            Scheduled scheduled = background().schedule(alarm("wake",
                    new Timing.At(Optional.empty(), LocalTime.of(10, 30))));

            assertThat(scheduled.isExact()).isFalse();
            assertThat(scheduler.asked).containsExactly(
                    "cancel notification wake", "notify wake at 2026-12-18T10:30 NEVER");
        }

        @Test
        @DisplayName("every day at a time repeats daily, and on a weekday repeats weekly")
        void repeats() {
            WokenBackground background = background();
            background.schedule(alarm("daily", new Timing.EveryDayAt(Optional.empty(), LocalTime.of(7, 0))));
            background.schedule(alarm("weekly",
                    new Timing.EveryDayAt(Optional.of(DayOfWeek.MONDAY), LocalTime.of(7, 0))));

            assertThat(scheduler.asked).contains(
                    "notify daily at 2026-12-19T07:00 DAILY", "notify weekly at 2026-12-21T07:00 WEEKLY");
        }

        @Test
        @DisplayName("a one-off, once heard, leaves the schedule but still names its script")
        void aOneOffHeardLeavesTheSchedule() {
            WokenBackground background = background();
            background.schedule(alarm("wake", new Timing.In(5, Timing.Unit.MINUTES)));

            Fired heard = background.hearAlarm("wake");

            assertThat(heard).isEqualTo(new Fired(Firing.Kind.ALARM, "wake"));
            assertThat(background.listScheduled()).isEmpty();
            assertThat(background.scriptOf(heard)).contains("wake.reb");
        }

        @Test
        @DisplayName("a repeating one, once heard, stays on the schedule, since the system repeats it")
        void aRepeatingOneStays() {
            WokenBackground background = background();
            background.schedule(alarm("daily", new Timing.EveryDayAt(Optional.empty(), LocalTime.of(7, 0))));

            background.hearAlarm("daily");

            assertThat(background.listScheduled()).hasSize(1);
        }

        @Test
        @DisplayName("one the system refuses is unreachable, and is left off the schedule as if never set")
        void aRefusedOneIsUnreachableAndNotKept() {
            WokenBackground background = background(new ARecordingScheduler(true) {
                @Override
                public void scheduleNotification(String name, LocalDateTime first, Repeat repeat) {
                    throw new BackgroundPort.Unreachable("the system refused the alarm " + name);
                }
            });

            assertThatThrownBy(() -> background.schedule(alarm("wake", new Timing.In(5, Timing.Unit.MINUTES))))
                    .isInstanceOf(BackgroundPort.Unreachable.class)
                    .hasMessage("the system refused the alarm wake");
            assertThat(background.listScheduled()).isEmpty();
            assertThat(background().listScheduled()).isEmpty();
        }

        @Test
        @DisplayName("cancelling takes its notification back, and answers whether there was one")
        void cancelling() {
            WokenBackground background = background();
            background.schedule(alarm("wake", new Timing.In(5, Timing.Unit.MINUTES)));

            assertThat(background.cancel("wake")).isTrue();
            assertThat(background.cancel("wake")).isFalse();
            assertThat(scheduler.asked).endsWith("cancel notification wake");
        }
    }

    @Nested
    @DisplayName("the schedule")
    class TheSchedule {

        @Test
        @DisplayName("is read back after a restart, in the order it was set")
        void isReadBack() {
            background().schedule(job("sync", 30));
            background().schedule(alarm("wake", new Timing.In(5, Timing.Unit.MINUTES)));

            assertThat(background().listScheduled()).extracting(each -> each.firing().name())
                    .containsExactly("sync", "wake");
        }

        @Test
        @DisplayName("a firing reaches the app through the firings it was given")
        void firingsReachTheApp() {
            firings.enqueue(new Fired(Firing.Kind.JOB, "sync"));

            assertThat(background().takeFired()).contains(new Fired(Firing.Kind.JOB, "sync"));
        }
    }

    @Nested
    @DisplayName("foreground-service")
    class ForegroundService {

        @Test
        @DisplayName("asks the system to keep the app running with the purpose, and to stop")
        void keepsRunning() {
            WokenBackground background = background();
            background.keepRunning("syncing photos");
            background.stopKeepingRunning();

            assertThat(scheduler.asked).containsExactly("keep running: syncing photos", "stop keeping running");
        }

        @Test
        @DisplayName("where the system cannot keep the app running, is unreachable, which a script hears as no-service")
        void whereItCannotItIsUnreachable() {
            WokenBackground background = background(new ARecordingScheduler(false));

            assertThatThrownBy(() -> background.keepRunning("syncing photos"))
                    .isInstanceOf(BackgroundPort.Unreachable.class);
        }
    }
}
