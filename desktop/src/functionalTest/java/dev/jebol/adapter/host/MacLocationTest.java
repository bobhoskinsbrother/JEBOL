package dev.jebol.adapter.host;

import dev.jebol.domain.host.LocationPort;
import dev.jebol.domain.host.LocationPrecision;
import dev.jebol.domain.host.LocationRequest;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RunsOn(value = TestTarget.DESKTOP_MAC, because = "macOS's own CoreLocation, over the Objective-C runtime")
class MacLocationTest {

    @Test
    @DisplayName("a process in no app bundle answers Unreachable, saying a packaged app is needed, and asks macOS nothing")
    void aProcessInNoBundleIsUnreachable() {
        MacLocation location = MacLocation.startedFor("dev.jebol.probe.location");

        assertThatThrownBy(() -> location.read(new LocationRequest(LocationPrecision.FINE, false), Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.Unreachable.class)
                .hasMessageContaining("a packaged app is needed");
    }
}
