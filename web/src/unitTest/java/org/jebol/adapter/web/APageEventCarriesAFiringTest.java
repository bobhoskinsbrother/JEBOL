package org.jebol.adapter.web;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class APageEventCarriesAFiringTest {

    @Test
    @DisplayName("a scheduled-job the service worker passed on reaches the worker as a firing")
    void readsAFiring() {
        PageEvent said = new PageEvent("""
                {"type":"fired","kind":"job","name":"sync"}""");

        assertThat(said.isFiring()).isTrue();
        assertThat(said.readFiring()).contains(new Fired(Firing.Kind.JOB, "sync"));
    }

    @Test
    @DisplayName("any other message is not a firing")
    void otherMessagesAreNot() {
        PageEvent said = new PageEvent("""
                {"type":"file","path":"main.reb","text":"print 1"}""");

        assertThat(said.isFiring()).isFalse();
        assertThat(said.readFiring()).isEmpty();
    }
}
