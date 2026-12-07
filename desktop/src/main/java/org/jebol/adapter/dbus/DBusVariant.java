package org.jebol.adapter.dbus;

public record DBusVariant(String signature, Object value) {

    public static DBusVariant ofString(String text) {
        return new DBusVariant("s", text);
    }

    public static DBusVariant ofBoolean(boolean truth) {
        return new DBusVariant("b", truth);
    }
}
