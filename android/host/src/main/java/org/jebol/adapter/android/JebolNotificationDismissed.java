package org.jebol.adapter.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class JebolNotificationDismissed extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String key = intent.getStringExtra(AndroidNotifications.KEY_EXTRA);
        if (key != null) {
            NotificationHub.dismissed(key);
        }
    }
}
