package org.jebol.android;

import android.content.ComponentName;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.service.notification.StatusBarNotification;

import androidx.test.platform.app.InstrumentationRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

public final class ShownNotifications {

    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private ShownNotifications() {
    }

    public static void startListening() throws InterruptedException {
        runListenerCommand("allow_listener");
        if (!TestNotificationListener.awaitConnected(PATIENCE)) {
            throw new IllegalStateException("Android did not connect the test's notification listener");
        }
    }

    public static void stopListening() {
        runListenerCommand("disallow_listener");
    }

    public static List<StatusBarNotification> awaitUntil(Predicate<List<StatusBarNotification>> met)
            throws InterruptedException {
        return TestNotificationListener.awaitPosted(met, PATIENCE);
    }

    private static void runListenerCommand(String command) {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String listener = new ComponentName(context, TestNotificationListener.class).flattenToString();
        ParcelFileDescriptor output = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("cmd notification " + command + " " + listener);
        try (InputStream untilFinished = new ParcelFileDescriptor.AutoCloseInputStream(output)) {
            untilFinished.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
