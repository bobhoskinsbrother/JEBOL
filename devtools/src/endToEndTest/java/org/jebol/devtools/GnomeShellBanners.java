package org.jebol.devtools;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusVariant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

final class GnomeShellBanners implements DesktopBanners {

    private static final String ACCESSIBLE = "org.a11y.atspi.Accessible";
    private static final String CACHE = "org.a11y.atspi.Cache";
    private static final String PROPERTIES = "org.freedesktop.DBus.Properties";
    private static final String ROOT = "/org/a11y/atspi/accessible/root";
    private static final String CACHE_PATH = "/org/a11y/atspi/cache";
    private static final long NOTIFICATION_ROLE = 101;
    private static final double BANNER_FROM_TOP = 100;

    private final DBusConnection accessibility;
    private final String shell;
    private final MutterPointer pointer;

    private GnomeShellBanners(DBusConnection accessibility, String shell, MutterPointer pointer) {
        this.accessibility = accessibility;
        this.shell = shell;
        this.pointer = pointer;
    }

    static GnomeShellBanners on(String sessionBus) throws Exception {
        String address;
        try (DBusConnection session = DBusConnection.open(sessionBus)) {
            address = (String) session.call("org.a11y.Bus", "/org/a11y/bus", "org.a11y.Bus", "GetAddress", "",
                    List.of()).getFirst();
        }
        DBusConnection accessibility = DBusConnection.open(address);
        List<?> applications = (List<?>) accessibility.call("org.a11y.atspi.Registry", ROOT, ACCESSIBLE,
                "GetChildren", "", List.of()).getFirst();
        for (Object application : applications) {
            String bus = (String) ((List<?>) application).getFirst();
            DBusVariant name = (DBusVariant) accessibility.call(bus, ROOT, PROPERTIES, "Get", "ss",
                    List.of(ACCESSIBLE, "Name")).getFirst();
            if ("gnome-shell".equals(name.value())) {
                return new GnomeShellBanners(accessibility, bus, MutterPointer.onPrimaryMonitor(sessionBus));
            }
        }
        accessibility.close();
        throw new IllegalStateException("gnome-shell is not on the accessibility bus at " + address);
    }

    @Override
    public Watching watchFor(String text) {
        return () -> {
            String said = DesktopBanners.awaitSeen(() -> "a GNOME notification saying " + text,
                    () -> findNotificationText(text));
            DesktopBanners.awaitSeen(() -> "a click taken by the GNOME banner saying " + text, () -> {
                pointer.clickAt(pointer.width() / 2.0, BANNER_FROM_TOP);
                return findNotificationText(text).isEmpty() ? Optional.of(said) : Optional.empty();
            });
            return said;
        };
    }

    private Optional<String> findNotificationText(String text) {
        Map<String, String> parents = new HashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Set<String> notifications = new HashSet<>();
        Optional<String> saying = Optional.empty();
        List<?> items = (List<?>) accessibility.call(shell, CACHE_PATH, CACHE, "GetItems", "", List.of()).getFirst();
        for (Object item : items) {
            List<?> fields = (List<?>) item;
            String path = (String) ((List<?>) fields.get(0)).get(1);
            parents.put(path, (String) ((List<?>) fields.get(2)).get(1));
            if (((Number) fields.get(7)).longValue() == NOTIFICATION_ROLE) {
                notifications.add(path);
            }
            if (fields.get(6) instanceof String name && !name.isEmpty()) {
                names.put(path, name);
                if (name.contains(text)) {
                    saying = Optional.of(path);
                }
            }
        }
        return saying.flatMap(path -> notificationAbove(path, parents, notifications))
                .map(notification -> textWithin(notification, parents, names));
    }

    private static String textWithin(String notification, Map<String, String> parents, Map<String, String> names) {
        List<String> said = new ArrayList<>();
        names.forEach((path, name) -> {
            for (String at = path; at != null && !at.equals(ROOT); at = parents.get(at)) {
                if (at.equals(notification)) {
                    said.add(name);
                    return;
                }
            }
        });
        return String.join(" | ", said);
    }

    private static Optional<String> notificationAbove(String path, Map<String, String> parents,
                                                      Set<String> notifications) {
        for (String at = path; at != null && !at.equals(ROOT); at = parents.get(at)) {
            if (notifications.contains(at)) {
                return Optional.of(at);
            }
        }
        return Optional.empty();
    }

    @Override
    public void close() {
        try {
            pointer.close();
        } finally {
            accessibility.close();
        }
    }
}
