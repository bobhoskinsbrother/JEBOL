package dev.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppsEndIsAlwaysToldTest {

    private final List<String> said = new ArrayList<>();

    @Test
    @DisplayName("an app that ends by itself ends with its own status, and nothing is said of it")
    void endsWithItsStatus() {
        assertThat(new ReportedRun(() -> 3, said::add).runToEnd()).isEqualTo(3);
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("an app that a fault in JEBOL or in Java ends has failed, and the fault is said")
    void saysWhatEndedIt() {
        int status = new ReportedRun(() -> {
            throw new AssertionError("no screen answers");
        }, said::add).runToEnd();

        assertThat(status).isEqualTo(1);
        assertThat(said).singleElement().asString().contains("AssertionError", "no screen answers").endsWith("\n");
    }
}
