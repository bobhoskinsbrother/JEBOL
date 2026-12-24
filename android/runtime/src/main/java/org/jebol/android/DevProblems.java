package org.jebol.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import java.util.Optional;

final class DevProblems extends BroadcastReceiver {

    private static final String PROBLEM_ACTION = "org.jebol.android.DEV_PROBLEM";
    private static final String PROBLEM_EXTRA = "problem";
    private static final String HELD_BY_ADB_ALONE = Manifest.permission.DUMP;

    private final Activity activity;
    private Optional<AlertDialog> showing = Optional.empty();

    DevProblems(Activity activity) {
        this.activity = activity;
    }

    void listen() {
        activity.registerReceiver(this, new IntentFilter(PROBLEM_ACTION), HELD_BY_ADB_ALONE, null,
                Context.RECEIVER_EXPORTED);
    }

    void stopListening() {
        activity.unregisterReceiver(this);
        dismiss();
    }

    void dismiss() {
        showing.ifPresent(AlertDialog::dismiss);
        showing = Optional.empty();
    }

    @Override
    public void onReceive(Context context, Intent sent) {
        String problem = sent.getStringExtra(PROBLEM_EXTRA);
        if (problem == null || activity.isFinishing()) {
            return;
        }
        dismiss();
        showing = Optional.of(new AlertDialog.Builder(activity)
                .setMessage(problem)
                .setPositiveButton(android.R.string.ok, null)
                .show());
    }
}
