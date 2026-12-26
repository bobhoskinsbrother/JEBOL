package dev.jebol.android.endtoend;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class TheAppOpensEndToEndTest {

    @Test
    @DisplayName("a cold launch brings the activity to the front and runs the bundled demo until its windows open")
    void opensTheBundledDemo() {
        TheApp app = TheApp.launchedAfreshWithWhatItCarries();

        assertThat(app.waitForLineStarting("open", Duration.ofSeconds(60))).isEqualTo("open");
    }
}
