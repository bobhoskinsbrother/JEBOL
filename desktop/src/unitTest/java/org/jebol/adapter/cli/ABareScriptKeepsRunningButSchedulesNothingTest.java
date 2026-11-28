package org.jebol.adapter.cli;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ABareScriptKeepsRunningButSchedulesNothingTest {

    private static final BackgroundPort BARE = new BareScriptBackground();

    @Test
    @DisplayName("a bare script's foreground-service only keeps the process running, so it asks nothing of the system")
    void foregroundServiceAsksNothing() {
        assertThatCode(() -> {
            BARE.keepRunning("Syncing");
            BARE.stopKeepingRunning();
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("a bare script cannot schedule, since it has no packaged app's identity to schedule under")
    void cannotSchedule() {
        assertThatExceptionOfType(BackgroundPort.Unreachable.class)
                .isThrownBy(() -> BARE.schedule(new Firing(Firing.Kind.JOB, "sync",
                        new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb")))
                .withMessage("a scheduled-job or an alarm needs a packaged app's identity, and a bare script has none");
    }
}
