package org.jebol.android;

import android.content.Context;

import org.jebol.adapter.android.AndroidBackground;
import org.jebol.adapter.android.AndroidHost;
import org.jebol.adapter.android.FiringHub;
import org.jebol.adapter.android.LogcatOutput;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

final class HeadlessFiring {

    private HeadlessFiring() {
    }

    static void deliver(Context context, Fired fired) {
        if (FiringHub.isAnAppRunning()) {
            FiringHub.deliver(fired);
            return;
        }
        AndroidBackground background = AndroidBackground.of(context);
        background.find(fired.name()).map(Firing::script).ifPresent(script -> {
            FiringHub.deliver(new Fired(fired.kind(), fired.name(), true));
            Bounds bounds = AppSession.appBounds();
            Interpreter interpreter = Interpreter.createOn(
                    AndroidHost.appPorts(context.getApplicationContext(), CarriedApp.read().asFiles(), () -> false, bounds)
                            .withBackground(background),
                    LogcatOutput.toLogcat(), bounds);
            interpreter.run("do %/" + script.replaceFirst("^/+", ""));
        });
    }
}
