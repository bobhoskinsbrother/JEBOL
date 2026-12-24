package org.jebol.android.endtoend;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AForegroundServiceKeepsTheScriptRunningEndToEndTest {

    private static final Duration PATIENCE = Duration.ofSeconds(90);
    private static final int TICKS_WHILE_IDLE = 10;

    private TheApp app;

    @AfterEach
    void wakeTheDeviceAndEndTheScript() {
        if (app != null) {
            app.shell("dumpsys deviceidle unforce");
            app.endProcess();
        }
    }

    private static int tickIn(String line) {
        return Integer.parseInt(line.split(" ")[1]);
    }

    @Test
    @DisplayName("with a foreground-service, the script's timer and network go on off screen in forced Doze")
    void theTimerAndNetworkGoOnInDoze() {
        app = TheApp.launchedAfresh(String.format("""
                foreground-service "Counting"
                n: 0
                forever [
                    n: n + 1
                    print rejoin ["tick " n " " either error? e: try [read/string http://%s:%s/] [form e/id] ["reached"]]
                    wait 2
                ]
                """, TheHost.address(), TheHost.port("hostPlainPort")));
        int before = tickIn(app.waitForLineStarting("tick ", PATIENCE));

        app.pressHome();
        app.shell("dumpsys deviceidle force-idle");
        String later = app.waitForLineStarting("tick " + (before + TICKS_WHILE_IDLE) + " ", PATIENCE);

        assertThat(later).endsWith(" reached");
    }
}
