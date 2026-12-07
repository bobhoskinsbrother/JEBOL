package org.jebol.adapter.host;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusMessage;
import org.jebol.adapter.dbus.DBusVariant;
import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class GnomeNotifications implements NotificationPort, AutoCloseable {

    public static final String SERVICE = "org.gtk.Notifications";
    private static final String PATH = "/org/gtk/Notifications";
    private static final String APPLICATION = "org.freedesktop.Application";
    private static final String CLICKED_ACTION = "notification-clicked";
    private static final String CLICKED_ACTION_IN_APP = "app." + CLICKED_ACTION;

    private final DBusConnection bus;
    private final String identity;
    private final List<String> clicksBeforeHearing = new ArrayList<>();
    private Optional<NotificationAnswers> hearer = Optional.empty();

    private GnomeNotifications(DBusConnection bus, String identity) {
        this.bus = bus;
        this.identity = identity;
    }

    public static GnomeNotifications claim(DBusConnection bus, String identity) {
        GnomeNotifications notifications = new GnomeNotifications(bus, identity);
        bus.serve(objectPathFor(identity), APPLICATION, notifications::answerApplication);
        bus.queueForName(identity);
        return notifications;
    }

    static String objectPathFor(String identity) {
        return "/" + identity.replace('.', '/').replace('-', '_');
    }

    private DBusConnection.Reply answerApplication(DBusMessage call) {
        if (call.member().filter("ActivateAction"::equals).isPresent()
                && CLICKED_ACTION.equals(call.body().getFirst())
                && call.body().get(1) instanceof List<?> parameters
                && !parameters.isEmpty()
                && parameters.getFirst() instanceof DBusVariant(String signature, String key)
                && signature.equals("s")) {
            clicked(key);
        }
        return DBusConnection.Reply.nothing();
    }

    private void clicked(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (this) {
            answers = hearer;
            if (answers.isEmpty()) {
                clicksBeforeHearing.add(key);
            }
        }
        answers.ifPresent(heard -> heard.clicked(key));
    }

    @Override
    public void show(Notification notification) {
        Map<String, DBusVariant> shown = new LinkedHashMap<>();
        shown.put("title", DBusVariant.ofString(notification.title()));
        notification.body().ifPresent(body -> shown.put("body", DBusVariant.ofString(body)));
        shown.put("default-action", DBusVariant.ofString(CLICKED_ACTION_IN_APP));
        shown.put("default-action-target", DBusVariant.ofString(notification.key()));
        try {
            bus.call(SERVICE, PATH, SERVICE, "AddNotification", "ssa{sv}",
                    List.of(identity, notification.key(), shown));
        } catch (DBusConnection.Failure refused) {
            throw new Unreachable("GNOME would not show " + identity + "'s notification: " + refused.getMessage());
        }
    }

    @Override
    public void takeBack(String key) {
        bus.call(SERVICE, PATH, SERVICE, "RemoveNotification", "ss", List.of(identity, key));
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

    @Override
    public void close() {
        bus.close();
    }
}
