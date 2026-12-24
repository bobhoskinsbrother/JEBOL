package org.jebol.android;

import android.content.Context;
import android.content.pm.ApplicationInfo;

final class DebugBuild {

    private DebugBuild() {
    }

    static boolean isRunning(Context context) {
        return (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }
}
