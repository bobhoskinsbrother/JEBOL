package org.jebol.adapter.host;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusMessage;
import org.jebol.adapter.dbus.DBusVariant;
import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

public final class FreedesktopNotifications implements NotificationPort, AutoCloseable {

    private static final String SERVICE = "org.freedesktop.Notifications";
    private static final String PATH = "/org/freedesktop/Notifications";
    private static final String DEFAULT_ACTION = "default";
    private static final String DEFAULT_ACTION_LABEL = "Open";
    private static final int SERVERS_OWN_TIMEOUT = -1;
    private static final long DISMISSED_BY_THE_USER = 2;
    private static final long NOTHING_TO_REPLACE = 0;

    private final Supplier<DBusConnection> connecting;
    private final String applicationName;
    private final Optional<String> desktopEntry;
    private final Map<String, Long> idsByKey = new HashMap<>();
    private final Map<Long, String> keysById = new HashMap<>();
    private final List<String> clicksBeforeHearing = new ArrayList<>();
    private Optional<DBusConnection> bus = Optional.empty();
    private Optional<NotificationAnswers> hearer = Optional.empty();

    public FreedesktopNotifications(Supplier<DBusConnection> connecting, String applicationName,
                                    Optional<String> desktopEntry) {
        this.connecting = connecting;
        this.applicationName = applicationName;
        this.desktopEntry = desktopEntry;
    }

    @Override
    public void show(Notification notification) {
        DBusConnection connected = connection();
        long replaces;
        synchronized (this) {
            replaces = idsByKey.getOrDefault(notification.key(), NOTHING_TO_REPLACE);
        }
        Map<String, DBusVariant> hints = new HashMap<>();
        desktopEntry.ifPresent(entry -> hints.put("desktop-entry", DBusVariant.ofString(entry)));
        long id;
        try {
            String body = notification.body()
                    .map(written -> readsMarkup(connected) ? XmlText.escape(written) : written)
                    .orElse("");
            id = (Long) connected.call(SERVICE, PATH, SERVICE, "Notify", "susssasa{sv}i", List.of(
                    applicationName, replaces, "", notification.title(), body,
                    List.of(DEFAULT_ACTION, DEFAULT_ACTION_LABEL), hints, SERVERS_OWN_TIMEOUT)).getFirst();
        } catch (DBusConnection.Failure refused) {
            throw new Unreachable("no notification service answered on this desktop: " + refused.getMessage());
        }
        synchronized (this) {
            idsByKey.put(notification.key(), id);
            keysById.put(id, notification.key());
        }
    }

    private static boolean readsMarkup(DBusConnection connected) {
        return connected.call(SERVICE, PATH, SERVICE, "GetCapabilities", "", List.of()).getFirst()
                instanceof List<?> abilities && abilities.contains("body-markup");
    }

    @Override
    public void takeBack(String key) {
        Optional<Long> id;
        synchronized (this) {
            id = Optional.ofNullable(idsByKey.remove(key));
            id.ifPresent(keysById::remove);
        }
        id.ifPresent(shown -> connection().call(SERVICE, PATH, SERVICE, "CloseNotification", "u", List.of(shown)));
    }

    @Override
    public void hear(NotificationAnswers answers) {
        List<String> held;
        synchronized (this) {
            hearer = Optional.of(answers);
            held = List.copyOf(clicksBeforeHearing);
            clicksBeforeHearing.clear();
        }
        held.forEach(answers::clicked);
    }

    private synchronized DBusConnection connection() {
        if (bus.isEmpty()) {
            DBusConnection opened;
            try {
                opened = connecting.get();
            } catch (UncheckedIOException | DBusConnection.Failure unreached) {
                throw new Unreachable("no session bus to show notifications on: " + unreached.getMessage());
            }
            opened.hear(SERVICE, "ActionInvoked", this::actionInvoked);
            opened.hear(SERVICE, "NotificationClosed", this::notificationClosed);
            bus = Optional.of(opened);
        }
        return bus.get();
    }

    private void actionInvoked(DBusMessage signal) {
        Optional<String> key = forget((Long) signal.body().getFirst());
        key.ifPresent(clicked -> {
            Optional<NotificationAnswers> answers;
            synchronized (this) {
                answers = hearer;
                if (answers.isEmpty()) {
                    clicksBeforeHearing.add(clicked);
                }
            }
            answers.ifPresent(heard -> heard.clicked(clicked));
        });
    }

    private void notificationClosed(DBusMessage signal) {
        Optional<String> key = forget((Long) signal.body().getFirst());
        if ((Long) signal.body().get(1) != DISMISSED_BY_THE_USER) {
            return;
        }
        Optional<NotificationAnswers> answers;
        synchronized (this) {
            answers = hearer;
        }
        key.ifPresent(dismissed -> answers.ifPresent(heard -> heard.dismissed(dismissed)));
    }

    private synchronized Optional<String> forget(long id) {
        Optional<String> key = Optional.ofNullable(keysById.remove(id));
        key.ifPresent(idsByKey::remove);
        return key;
    }

    @Override
    public synchronized void close() {
        bus.ifPresent(DBusConnection::close);
        bus = Optional.empty();
    }
}
