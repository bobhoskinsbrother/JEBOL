package org.jebol.adapter.host;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.io.UncheckedIOException;
import java.util.Optional;

public final class LinuxNotifications {

    private static final String BARE_SCRIPT_NAME = "JEBOL";

    private LinuxNotifications() {
    }

    public static NotificationPort forLaunch(Optional<String> packagedIdentity, Optional<String> sessionBus) {
        if (sessionBus.isEmpty()) {
            return new WithoutASessionBus();
        }
        String address = sessionBus.get();
        if (packagedIdentity.isPresent()) {
            Optional<GnomeNotifications> gnome = gnomeFor(packagedIdentity.get(), address);
            if (gnome.isPresent()) {
                return gnome.get();
            }
        }
        return new FreedesktopNotifications(() -> DBusConnection.open(address),
                packagedIdentity.orElse(BARE_SCRIPT_NAME), packagedIdentity);
    }

    private static Optional<GnomeNotifications> gnomeFor(String identity, String address) {
        DBusConnection bus;
        try {
            bus = DBusConnection.open(address);
        } catch (UncheckedIOException | DBusConnection.Failure unreached) {
            return Optional.empty();
        }
        if (!bus.isNameOwned(GnomeNotifications.SERVICE)) {
            bus.close();
            return Optional.empty();
        }
        return Optional.of(GnomeNotifications.claim(bus, identity));
    }

    private static final class WithoutASessionBus implements NotificationPort {

        @Override
        public void show(Notification notification) {
            throw new Unreachable("no session bus to show notifications on: neither DBUS_SESSION_BUS_ADDRESS "
                    + "nor XDG_RUNTIME_DIR names one");
        }

        @Override
        public void takeBack(String key) {
        }

        @Override
        public void hear(NotificationAnswers answers) {
        }
    }
}
