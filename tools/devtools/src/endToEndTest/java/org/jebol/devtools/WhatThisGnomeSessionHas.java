package org.jebol.devtools;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.testing.Needs;
import org.jebol.testing.RequirementCheck;

import java.io.UncheckedIOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class WhatThisGnomeSessionHas implements RequirementCheck {

    private static final String GTK_NOTIFICATIONS = "org.gtk.Notifications";
    private static final String DISPLAY_CONFIG = "org.gnome.Mutter.DisplayConfig";

    @Override
    public Set<Needs> answers() {
        return EnumSet.of(Needs.GNOME_DESKTOP);
    }

    @Override
    public Optional<String> shortfall(Needs need) {
        Optional<String> address = DBusConnection.sessionBusAddress(System.getenv());
        if (address.isEmpty()) {
            return Optional.of("this runs with no session bus; ci try-linux runs it in CI's GNOME session");
        }
        try (DBusConnection bus = DBusConnection.open(address.get())) {
            if (!bus.isNameOwned(GTK_NOTIFICATIONS)) {
                return Optional.of("no GNOME Shell owns " + GTK_NOTIFICATIONS + " on this session bus;"
                        + " ci try-linux runs it in CI's GNOME session");
            }
            List<Object> state = bus.call(DISPLAY_CONFIG, "/org/gnome/Mutter/DisplayConfig", DISPLAY_CONFIG,
                    "GetCurrentState", "", List.of());
            if (((List<?>) state.get(2)).isEmpty()) {
                return Optional.of("GNOME has no monitor on, so it shows no banner to click");
            }
            return Optional.empty();
        } catch (UncheckedIOException | DBusConnection.Failure unreached) {
            return Optional.of("the session bus could not be asked: " + unreached.getMessage());
        }
    }

    @Override
    public boolean requirementsMustBeMet() {
        return Boolean.getBoolean("jebol.requirementsMustBeMet");
    }
}
