package org.jebol.adapter.cli;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class APackagedAppIsToldWhichFiringStartedItTest {

    @Test
    @DisplayName("--fired job sync says the scheduled-job named sync started it")
    void readsAJob() {
        assertThat(PackagedApp.firedFrom(new String[]{"--fired", "job", "sync", "main.reb"}))
                .contains(new Fired(Firing.Kind.JOB, "sync"));
    }

    @Test
    @DisplayName("--fired alarm wake says the alarm named wake started it")
    void readsAnAlarm() {
        assertThat(PackagedApp.firedFrom(new String[]{"--fired", "alarm", "wake"}))
                .contains(new Fired(Firing.Kind.ALARM, "wake"));
    }

    @Test
    @DisplayName("without it, nothing fired")
    void withoutItNothingFired() {
        assertThat(PackagedApp.firedFrom(new String[]{"main.reb"})).isEmpty();
    }

    @Test
    @DisplayName("--fired and its two values are JEBOL's, never handed to the script")
    void isNotHandedToTheScript() {
        assertThat(Repl.argumentsWithoutJebolOnlySwitches(new String[]{"--fired", "job", "sync", "main.reb"}))
                .containsExactly("main.reb");
    }
}
