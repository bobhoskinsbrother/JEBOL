package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class WhatAnAppDoesIsToldByItsNewestRunTest {

    private final Debuggee debuggee = new Debuggee();

    private void begin(int run) {
        debuggee.hear("runBegan", Message.empty().with("run", run));
    }

    private void print(String text) {
        debuggee.hear("output", Message.empty().with("output", text));
    }

    private boolean hasNews() {
        return debuggee.awaitNews(Optional.empty(), Duration.ZERO);
    }

    @Test
    @DisplayName("what a run printed is left out once another has begun, and is told once")
    void onlyTheNewestRunsTextIsTold() {
        begin(1);
        print("old");
        begin(2);
        print("new");

        assertThat(debuggee.takePrinted()).isEqualTo("new");
        assertThat(debuggee.takePrinted()).isEmpty();
    }

    @Test
    @DisplayName("a run that waits is news until it stops, and another run begins with none")
    void waitingIsNews() {
        begin(1);
        assertThat(hasNews()).isFalse();
        debuggee.hear("runWaits", Message.empty());
        assertThat(hasNews()).isTrue();

        begin(2);
        assertThat(hasNews()).isFalse();

        debuggee.hear("stopped", Message.empty().with("reason", "pause"));
        assertThat(hasNews()).isTrue();
        debuggee.willGoOn();
        assertThat(hasNews()).isFalse();
    }

    @Test
    @DisplayName("of a great deal of text the end is kept, and the answer says that the rest is left out")
    void theEndOfLongTextIsKept() {
        begin(1);
        print("x".repeat(30_000));
        print("the end");

        assertThat(debuggee.takePrinted()).startsWith("(what was printed before this is left out)\nx")
                .endsWith("xthe end").hasSizeLessThan(20_100);
    }

    @Test
    @DisplayName("an app whose process is gone has ended, and is not waited for")
    void aLostAppHasEnded() {
        begin(1);
        debuggee.tellLost();

        assertThat(debuggee.awaitRun(2, Duration.ofMinutes(1))).isTrue();
        assertThat(debuggee.ending()).contains("The app's process has ended.");
    }
}
