package org.jebol.adapter.host;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "a Windows service answers Windows' service control manager")
class AWindowsServiceIsStartedOnlyByWindowsTest {

    @Test
    @DisplayName("a service started by hand, not by the service control manager, says so and runs nothing")
    void aServiceStartedByHandSaysSo() {
        AtomicBoolean ran = new AtomicBoolean();

        assertThatIllegalStateException()
                .isThrownBy(() -> WindowsServiceHost.run("org.jebol.test.service", () -> ran.set(true)))
                .withMessageContaining("as a service");
        assertThat(ran).isFalse();
    }
}
