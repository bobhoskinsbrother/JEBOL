package org.jebol.android.functional;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.service.notification.StatusBarNotification;

import androidx.test.platform.app.InstrumentationRegistry;

import org.jebol.adapter.android.AndroidBackground;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheAndroidBackgroundTest {

    private static final Firing SYNC = new Firing(Firing.Kind.JOB, "sync",
            new Timing.Every(30, Timing.Unit.MINUTES), "sync.reb");
    private static final Firing SOON = new Firing(Firing.Kind.JOB, "soon",
            new Timing.Every(1, Timing.Unit.MINUTES), "soon.reb");
    private static final Firing WAKE = new Firing(Firing.Kind.ALARM, "wake",
            new Timing.At(Optional.empty(), LocalTime.of(7, 0)), "morning.reb");

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private AndroidBackground background;

    @BeforeEach
    void startTheBackground() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        background = AndroidBackground.of(context);
        background.listScheduled().forEach(scheduled -> background.cancel(scheduled.firing().name()));
    }

    @AfterEach
    void leaveNothingSet() {
        background.listScheduled().forEach(scheduled -> background.cancel(scheduled.firing().name()));
        background.stopKeepingRunning();
    }

    private JobScheduler jobs() {
        return context.getSystemService(JobScheduler.class);
    }

    @Test
    @DisplayName("a scheduled-job is a persisted periodic job, run every interval asked")
    void aJobIsAPeriodicJob() {
        background.schedule(SYNC);

        JobInfo job = jobs().getPendingJob(AndroidBackground.jobIdFor("sync"));
        assertThat(job).isNotNull();
        assertThat(job.isPeriodic()).isTrue();
        assertThat(job.isPersisted()).isTrue();
        assertThat(Duration.ofMillis(job.getIntervalMillis())).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("a scheduled-job asked more often than Android's fifteen minutes runs every fifteen")
    void aJobIsStretchedToAndroidsFloor() {
        background.schedule(SOON);

        assertThat(Duration.ofMillis(jobs().getPendingJob(AndroidBackground.jobIdFor("soon")).getIntervalMillis()))
                .isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    @DisplayName("an alarm is set with Android's alarm manager, exactly where the app may set exact alarms")
    void anAlarmIsSet() {
        Scheduled scheduled = background.schedule(WAKE);

        assertThat(AndroidBackground.hasPendingAlarm(context, "wake")).isTrue();
        assertThat(scheduled.isExact()).isEqualTo(context.getSystemService(AlarmManager.class).canScheduleExactAlarms());
    }

    @Test
    @DisplayName("an alarm that fires once still names its script to the app's own background, though hearing it took it off the schedule")
    void aHeardOneOffAlarmNamesItsScript() {
        background.schedule(WAKE);

        AndroidBackground.of(context).heardAlarm("wake");

        assertThat(background.listScheduled()).isEmpty();
        assertThat(background.scriptOf(new Fired(Firing.Kind.ALARM, "wake"))).contains("morning.reb");
    }

    @Test
    @DisplayName("what is scheduled is read back after the app restarts, and cancel removes it from Android too")
    void listsAndCancels() {
        background.schedule(SYNC);
        background.schedule(WAKE);

        AndroidBackground restarted = AndroidBackground.of(context);
        assertThat(restarted.listScheduled()).extracting(scheduled -> scheduled.firing().name())
                .containsExactly("sync", "wake");

        assertThat(restarted.cancel("sync")).isTrue();
        assertThat(restarted.cancel("wake")).isTrue();
        assertThat(restarted.cancel("wake")).isFalse();
        assertThat(jobs().getPendingJob(AndroidBackground.jobIdFor("sync"))).isNull();
        assertThat(AndroidBackground.hasPendingAlarm(context, "wake")).isFalse();
    }

    @Test
    @DisplayName("foreground-service runs a foreground service whose ongoing notification says its purpose, until stopped")
    void foregroundServiceShowsItsNotification() throws Exception {
        background.keepRunning("Syncing your notes");

        assertThat(waitForNotificationSaying("Syncing your notes", true)).isTrue();

        background.stopKeepingRunning();

        assertThat(waitForNotificationSaying("Syncing your notes", false)).isTrue();
    }

    private boolean waitForNotificationSaying(String text, boolean shown) throws InterruptedException {
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        long giveUpAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        Object changed = AndroidBackground.notificationsChanged();
        synchronized (changed) {
            while (isShowing(notifications.getActiveNotifications(), text) != shown) {
                long left = giveUpAt - System.nanoTime();
                if (left <= 0) {
                    return false;
                }
                TimeUnit.NANOSECONDS.timedWait(changed, left);
            }
        }
        return true;
    }

    private static boolean isShowing(StatusBarNotification[] active, String text) {
        return Arrays.stream(active).anyMatch(each -> each.isOngoing()
                && text.equals(String.valueOf(each.getNotification().extras.getCharSequence("android.text"))));
    }
}
