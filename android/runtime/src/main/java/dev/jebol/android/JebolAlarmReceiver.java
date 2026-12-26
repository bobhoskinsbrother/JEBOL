package dev.jebol.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import dev.jebol.adapter.android.AndroidBackground;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;

public final class JebolAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String name = AndroidBackground.nameIn(intent);
        PendingResult finishing = goAsync();
        InterpreterThreads.start("jebol-alarm", () -> {
            try {
                AndroidBackground.of(context).heardAlarm(name);
                AppSession.dispatch(context, new Fired(Firing.Kind.ALARM, name));
            } finally {
                finishing.finish();
            }
        });
    }
}
