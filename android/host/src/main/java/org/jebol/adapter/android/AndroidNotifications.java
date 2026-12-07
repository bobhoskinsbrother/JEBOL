package org.jebol.adapter.android;

import android.Manifest;
import android.app.Notification.Builder;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.Supplier;

public final class AndroidNotifications implements NotificationPort {

    public static final String CLICKED_EXTRA = "org.jebol.notification-clicked";
    static final String KEY_EXTRA = "org.jebol.notification-key";
    private static final String CHANNEL = "jebol-notifications";
    private static final int ONE_PER_TAG = 0;

    private final Context context;
    private final Optional<ActivityRequests> requests;
    private final Supplier<Intent> reopening;
    private boolean channelMade;

    public AndroidNotifications(Context context, Optional<ActivityRequests> requests, Supplier<Intent> reopening) {
        this.context = context;
        this.requests = requests;
        this.reopening = reopening;
    }

    public static Optional<String> takeClickFrom(Intent intent) {
        if (intent == null) {
            return Optional.empty();
        }
        Optional<String> key = Optional.ofNullable(intent.getStringExtra(CLICKED_EXTRA));
        intent.removeExtra(CLICKED_EXTRA);
        key.ifPresent(NotificationHub::clicked);
        return key;
    }

    @Override
    public void show(Notification notification) {
        requireAllowed();
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        makeChannel(manager);
        String key = notification.key();
        Builder shown = new Builder(context, CHANNEL)
                .setContentTitle(notification.title())
                .setSmallIcon(context.getApplicationInfo().icon != 0 ? context.getApplicationInfo().icon
                        : android.R.drawable.ic_dialog_info)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, key.hashCode(), clickIntent(key),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(PendingIntent.getBroadcast(context, key.hashCode(),
                        new Intent(context, JebolNotificationDismissed.class).putExtra(KEY_EXTRA, key),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        notification.body().ifPresent(shown::setContentText);
        manager.notify(key, ONE_PER_TAG, shown.build());
    }

    private Intent clickIntent(String key) {
        return new Intent(reopening.get())
                .putExtra(CLICKED_EXTRA, key)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private void requireAllowed() {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (!isDeclared()) {
            throw new Unreachable("the app does not list notifications under uses in its app.reb");
        }
        if (requests.isEmpty()) {
            throw new Unreachable("no screen of the app's is open to ask the user to allow notifications");
        }
        if (!requests.get().requestPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            throw new RefusedByUser();
        }
    }

    private boolean isDeclared() {
        try {
            String[] requested = context.getPackageManager().getPackageInfo(context.getPackageName(),
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS)).requestedPermissions;
            return requested != null && Arrays.asList(requested).contains(Manifest.permission.POST_NOTIFICATIONS);
        } catch (PackageManager.NameNotFoundException unknown) {
            return false;
        }
    }

    private void makeChannel(NotificationManager manager) {
        if (!channelMade) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    context.getApplicationInfo().loadLabel(context.getPackageManager()),
                    NotificationManager.IMPORTANCE_DEFAULT));
            channelMade = true;
        }
    }

    @Override
    public void takeBack(String key) {
        context.getSystemService(NotificationManager.class).cancel(key, ONE_PER_TAG);
    }

    @Override
    public void hear(NotificationAnswers answers) {
        NotificationHub.hear(answers);
    }
}
