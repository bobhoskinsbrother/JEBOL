package org.jebol.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.jebol.adapter.android.AndroidBackground;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

public final class JebolAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String name = AndroidBackground.nameIn(intent);
        PendingResult finishing = goAsync();
        InterpreterThreads.start("jebol-alarm", () -> {
            try {
                HeadlessFiring.deliver(context, new Fired(Firing.Kind.ALARM, name));
                AndroidBackground.of(context).heardAlarm(name);
            } finally {
                finishing.finish();
            }
        });
    }
}
