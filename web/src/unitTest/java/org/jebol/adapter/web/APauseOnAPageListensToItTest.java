package org.jebol.adapter.web;

import org.jebol.domain.host.PausePort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class APauseOnAPageListensToItTest {

    @Test
    @DisplayName("each slice of a wait takes what the page posted once it has passed, so a port that is not the screen hears the page")
    void takesThePagesMessagesAfterEachSlice() {
        List<String> happened = new ArrayList<>();
        PageListeningPause pause = new PageListeningPause(milliseconds -> {
            happened.add("paused " + milliseconds);
            return false;
        }, () -> happened.add("took the page's messages"));

        assertThat(pause.pauseFor(50)).isFalse();
        assertThat(happened).containsExactly("paused 50", "took the page's messages");
    }

    @Test
    @DisplayName("waking it wakes the pause it wraps")
    void wakes() {
        List<String> happened = new ArrayList<>();
        PageListeningPause pause = new PageListeningPause(new PausePort() {
            @Override
            public boolean pauseFor(long milliseconds) {
                return true;
            }

            @Override
            public void wake() {
                happened.add("woken");
            }
        }, () -> { });

        pause.wake();
        assertThat(happened).containsExactly("woken");
    }
}
