package dev.jebol.adapter.cli;

import dev.jebol.adapter.dbus.DBusConnection;
import dev.jebol.adapter.host.LinuxNotifications;
import dev.jebol.adapter.host.MacNotifications;
import dev.jebol.adapter.host.WindowsToasts;
import dev.jebol.domain.host.Notification;
import dev.jebol.domain.host.NotificationAnswers;
import dev.jebol.domain.host.NotificationPort;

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
