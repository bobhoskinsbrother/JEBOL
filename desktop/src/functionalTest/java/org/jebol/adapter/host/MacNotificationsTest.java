package org.jebol.adapter.host;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RunsOn(value = TestTarget.DESKTOP_MAC, because = "macOS's own notification centre, over the Objective-C runtime")
class MacNotificationsTest {

    @Test
    @DisplayName("a process in no app bundle answers Unreachable, saying a packaged app is needed, and does not touch the centre")
    void aProcessInNoBundleIsUnreachable() {
        MacNotifications notifications = MacNotifications.startedFor("org.jebol.probe.notifications");

        assertThatThrownBy(() -> notifications.show(new Notification("tinbox", "Backup", Optional.empty())))
                .isInstanceOf(NotificationPort.Unreachable.class)
                .hasMessageContaining("a packaged app is needed");
    }
}
