package org.jebol.adapter.host;

import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RunsOn(value = TestTarget.DESKTOP_MAC, because = "macOS's own CoreLocation, over the Objective-C runtime")
class MacLocationTest {

    @Test
    @DisplayName("a process in no app bundle answers Unreachable, saying a packaged app is needed, and asks macOS nothing")
    void aProcessInNoBundleIsUnreachable() {
        MacLocation location = MacLocation.startedFor("org.jebol.probe.location");

        assertThatThrownBy(() -> location.read(new LocationRequest(LocationPrecision.FINE, false), Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.Unreachable.class)
                .hasMessageContaining("a packaged app is needed");
    }
}
