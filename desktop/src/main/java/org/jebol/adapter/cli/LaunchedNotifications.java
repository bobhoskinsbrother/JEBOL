package org.jebol.adapter.cli;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.host.LinuxNotifications;
import org.jebol.adapter.host.MacNotifications;
import org.jebol.adapter.host.WindowsToasts;
import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class LaunchedNotifications {

    private LaunchedNotifications() {
    }

    static NotificationPort forLaunch(Optional<PackagedApp> packaged, Optional<String> launcher, String systemName,
                                      Map<String, String> environment) {
        String system = systemName.toLowerCase(Locale.ROOT);
        if (system.startsWith("linux")) {
            return LinuxNotifications.forLaunch(
                    packaged.filter(app -> launcher.isPresent()).map(PackagedApp::identity),
                    DBusConnection.sessionBusAddress(environment));
        }
        if (system.startsWith("windows") && launcher.isPresent() && packaged.isPresent()) {
            return WindowsToasts.startedFor(packaged.get().identity());
        }
        if (system.startsWith("mac") && launcher.isPresent() && packaged.isPresent()) {
            return MacNotifications.startedFor(packaged.get().identity());
        }
        return new NeedingAPackagedApp();
    }

    private static final class NeedingAPackagedApp implements NotificationPort {

        @Override
        public void show(Notification notification) {
            throw new Unreachable("a packaged app is needed: this system shows notifications only for an "
                    + "app it has installed");
        }

        @Override
        public void takeBack(String key) {
        }

        @Override
        public void hear(NotificationAnswers answers) {
        }
    }
}
