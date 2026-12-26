package dev.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppsScriptRunsUntilItEndsTest {

    @Test
    @DisplayName("an app's script has no deadline, however long it has been running")
    void anAppsScriptHasNoDeadline() {
        assertThat(Bounds.forApp().computeDeadline(0)).isEqualTo(Long.MAX_VALUE);
        assertThat(Bounds.forApp().computeDeadline(Duration.ofDays(365).toNanos())).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    @DisplayName("a request's script still has the standard deadline, which an app's does not share")
    void aRequestsScriptKeepsItsDeadline() {
        assertThat(Bounds.standard().computeDeadline(0)).isLessThan(Long.MAX_VALUE);
    }
}
