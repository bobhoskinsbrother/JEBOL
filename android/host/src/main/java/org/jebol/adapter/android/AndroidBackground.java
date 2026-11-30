package org.jebol.adapter.android;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PersistableBundle;

import org.jebol.adapter.host.KeptFirings;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;

import java.io.File;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class AndroidBackground implements BackgroundPort {

    public static final String NAME = "org.jebol.firing";
    private static final String JOB_SERVICE = "org.jebol.android.JebolJobService";
    private static final String ALARM_RECEIVER = "org.jebol.android.JebolAlarmReceiver";
    private static final String ALARM_ACTION = "org.jebol.ALARM";
    private static final String ALARM_SCHEME = "jebol-alarm";
    private static final String KEPT = "scheduled-firings.txt";
    private static final Duration SHORTEST_JOB_INTERVAL = Duration.ofMinutes(15);
    private static final Object NOTIFICATIONS_CHANGED = new Object();

    private final Context context;
    private static final Map<String, Firing> HEARD_ONE_OFFS = new ConcurrentHashMap<>();

    private final KeptFirings kept;

    private AndroidBackground(Context context, KeptFirings kept) {
        this.context = context;
        this.kept = kept;
    }

    public static AndroidBackground of(Context context) {
        Context application = context.getApplicationContext();
        return new AndroidBackground(application, new KeptFirings(new File(application.getFilesDir(), KEPT).toPath()));
    }

    public static int jobIdFor(String name) {
        return name.hashCode() & Integer.MAX_VALUE;
    }

    public static boolean hasPendingAlarm(Context context, String name) {
        return PendingIntent.getBroadcast(context, jobIdFor(name), alarmIntent(context, name),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE) != null;
    }

    public static Object notificationsChanged() {
        return NOTIFICATIONS_CHANGED;
    }

    static void tellNotificationsChanged() {
        synchronized (NOTIFICATIONS_CHANGED) {
            NOTIFICATIONS_CHANGED.notifyAll();
        }
    }

    @Override
    public void keepRunning(String purpose) {
        try {
            context.startForegroundService(new Intent(context, JebolForegroundService.class)
                    .putExtra(JebolForegroundService.PURPOSE, purpose));
        } catch (SecurityException notDeclared) {
            throw new Unreachable("this app does not declare foreground-service in app.reb's uses");
        }
    }

    @Override
    public void stopKeepingRunning() {
        context.stopService(new Intent(context, JebolForegroundService.class));
    }

    @Override
    public Scheduled schedule(Firing firing) {
        cancelOnAndroid(firing.name());
        boolean exact = firing.kind() == Firing.Kind.JOB ? scheduleJob(firing) : setAlarm(firing);
        kept.keep(firing);
        return new Scheduled(firing, exact);
    }

    @Override
    public boolean cancel(String name) {
        if (!kept.forget(name)) {
            return false;
        }
        cancelOnAndroid(name);
        return true;
    }

    @Override
    public List<Scheduled> listScheduled() {
        return kept.read().stream().map(firing -> new Scheduled(firing,
                firing.kind() == Firing.Kind.JOB || alarms().canScheduleExactAlarms())).toList();
    }

    @Override
    public Optional<Fired> takeFired() {
        return FiringHub.take();
    }

    public Optional<Firing> find(String name) {
        return kept.find(name);
    }

    @Override
    public Optional<String> scriptOf(Fired heard) {
        return Optional.ofNullable(HEARD_ONE_OFFS.get(heard.name())).map(Firing::script)
                .or(() -> BackgroundPort.super.scriptOf(heard));
    }

    public void heardAlarm(String name) {
        find(name).ifPresent(firing -> {
            if (firing.timing().isOneOff()) {
                HEARD_ONE_OFFS.put(name, firing);
                cancel(name);
            } else {
                setAlarm(firing);
            }
        });
    }

    public void setAlarmsAgain() {
        kept.read().stream().filter(firing -> firing.kind() == Firing.Kind.ALARM).forEach(this::setAlarm);
    }

    private boolean scheduleJob(Firing firing) {
        Timing.Every every = (Timing.Every) firing.timing();
        Duration asked = every.unit().times(every.count());
        PersistableBundle named = new PersistableBundle();
        named.putString(NAME, firing.name());
        context.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(jobIdFor(firing.name()),
                new ComponentName(context.getPackageName(), JOB_SERVICE))
                .setPeriodic(Math.max(asked.toMillis(), SHORTEST_JOB_INTERVAL.toMillis()))
                .setPersisted(true)
                .setExtras(named)
                .build());
        return true;
    }

    private boolean setAlarm(Firing firing) {
        long at = firing.timing().nextFiringAfter(LocalDateTime.now())
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        PendingIntent firingIntent = PendingIntent.getBroadcast(context, jobIdFor(firing.name()),
                alarmIntent(context, firing.name()), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms = alarms();
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, firingIntent);
            return true;
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, firingIntent);
        return false;
    }

    private void cancelOnAndroid(String name) {
        context.getSystemService(JobScheduler.class).cancel(jobIdFor(name));
        PendingIntent set = PendingIntent.getBroadcast(context, jobIdFor(name), alarmIntent(context, name),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (set != null) {
            alarms().cancel(set);
            set.cancel();
        }
    }

    private AlarmManager alarms() {
        return context.getSystemService(AlarmManager.class);
    }

    private static Intent alarmIntent(Context context, String name) {
        return new Intent(ALARM_ACTION, Uri.fromParts(ALARM_SCHEME, name, null))
                .setComponent(new ComponentName(context.getPackageName(), ALARM_RECEIVER));
    }

    public static String nameIn(Intent alarm) {
        return alarm.getData() == null ? "" : alarm.getData().getSchemeSpecificPart();
    }
}
