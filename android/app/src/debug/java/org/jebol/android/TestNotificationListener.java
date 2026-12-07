package org.jebol.android;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public final class TestNotificationListener extends NotificationListenerService {

    private static final Object CHANGED = new Object();
    private static final Map<String, StatusBarNotification> POSTED = new LinkedHashMap<>();
    private static boolean connected;

    public static boolean awaitConnected(Duration patience) throws InterruptedException {
        synchronized (CHANGED) {
            return await(() -> connected, patience);
        }
    }

    public static List<StatusBarNotification> awaitPosted(Predicate<List<StatusBarNotification>> met,
            Duration patience) throws InterruptedException {
        synchronized (CHANGED) {
            await(() -> met.test(new ArrayList<>(POSTED.values())), patience);
            return new ArrayList<>(POSTED.values());
        }
    }

    private static boolean await(BooleanSupplier met, Duration patience) throws InterruptedException {
        long giveUpAt = System.nanoTime() + patience.toNanos();
        while (!met.getAsBoolean()) {
            long left = giveUpAt - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            TimeUnit.NANOSECONDS.timedWait(CHANGED, left);
        }
        return true;
    }

    @Override
    public void onListenerConnected() {
        synchronized (CHANGED) {
            connected = true;
            CHANGED.notifyAll();
        }
    }

    @Override
    public void onListenerDisconnected() {
        synchronized (CHANGED) {
            connected = false;
            POSTED.clear();
            CHANGED.notifyAll();
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification posted) {
        if (posted.getPackageName().equals(getPackageName())) {
            synchronized (CHANGED) {
                POSTED.put(posted.getKey(), posted);
                CHANGED.notifyAll();
            }
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification removed) {
        synchronized (CHANGED) {
            POSTED.remove(removed.getKey());
            CHANGED.notifyAll();
        }
    }
}
