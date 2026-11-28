package org.jebol.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.jebol.adapter.android.AndroidBackground;

public final class JebolBootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            AndroidBackground.of(context).setAlarmsAgain();
        }
    }
}
