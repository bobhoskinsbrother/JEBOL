package org.jebol.devtools;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusVariant;

import java.util.List;

record GnomeShellAccessibility(DBusConnection connection, String shell) {

    private static final String ACCESSIBLE = "org.a11y.atspi.Accessible";
    private static final String PROPERTIES = "org.freedesktop.DBus.Properties";
    private static final String ROOT = "/org/a11y/atspi/accessible/root";
    private static final String REGISTRY = "org.a11y.atspi.Registry";
    private static final String REGISTRY_PATH = "/org/a11y/atspi/registry";

    static GnomeShellAccessibility connect(String sessionBus) {
        String address;
        try (DBusConnection session = DBusConnection.open(sessionBus)) {
            address = (String) session.call("org.a11y.Bus", "/org/a11y/bus", "org.a11y.Bus", "GetAddress", "",
                    List.of()).getFirst();
        }
        DBusConnection accessibility = DBusConnection.open(address);
        activateApplicationBridges(accessibility);
        List<?> applications = (List<?>) accessibility.call(REGISTRY, ROOT, ACCESSIBLE, "GetChildren", "",
                List.of()).getFirst();
        for (Object application : applications) {
            String bus = (String) ((List<?>) application).getFirst();
            DBusVariant name = (DBusVariant) accessibility.call(bus, ROOT, PROPERTIES, "Get", "ss",
                    List.of(ACCESSIBLE, "Name")).getFirst();
            if ("gnome-shell".equals(name.value())) {
                return new GnomeShellAccessibility(accessibility, bus);
            }
        }
        accessibility.close();
        throw new IllegalStateException("gnome-shell is not on the accessibility bus at " + address);
    }

    private static void activateApplicationBridges(DBusConnection accessibility) {
        accessibility.call(REGISTRY, REGISTRY_PATH, REGISTRY, "RegisterEvent", "sass",
                List.of("object:children-changed", List.of(), ""));
    }
}
