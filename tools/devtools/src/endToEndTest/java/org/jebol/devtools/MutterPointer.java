package org.jebol.devtools;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusVariant;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class MutterPointer implements AutoCloseable {

    private static final String REMOTE_DESKTOP = "org.gnome.Mutter.RemoteDesktop";
    private static final String REMOTE_DESKTOP_SESSION = REMOTE_DESKTOP + ".Session";
    private static final String SCREEN_CAST = "org.gnome.Mutter.ScreenCast";
    private static final String SCREEN_CAST_STREAM = SCREEN_CAST + ".Stream";
    private static final String PROPERTIES = "org.freedesktop.DBus.Properties";
    private static final String DISPLAY_CONFIG = "org.gnome.Mutter.DisplayConfig";
    private static final int PRIMARY_FIELD = 4;
    private static final int MONITORS_FIELD = 5;
    private static final int LEFT_BUTTON = 0x110;
    private static final long CURSOR_EMBEDDED = 1;
    private static final long STREAM_PATIENCE_SECONDS = 10;

    private final DBusConnection bus;
    private final String session;
    private final String stream;
    private final int width;
    private final int height;

    private MutterPointer(DBusConnection bus, String session, String stream, int width, int height) {
        this.bus = bus;
        this.session = session;
        this.stream = stream;
        this.width = width;
        this.height = height;
    }

    static MutterPointer onPrimaryMonitor(String sessionBus) throws Exception {
        DBusConnection bus = DBusConnection.open(sessionBus);
        String session = (String) bus.call(REMOTE_DESKTOP, "/org/gnome/Mutter/RemoteDesktop", REMOTE_DESKTOP,
                "CreateSession", "", List.of()).getFirst();
        String sessionId = (String) ((DBusVariant) bus.call(REMOTE_DESKTOP, session, PROPERTIES, "Get", "ss",
                List.of(REMOTE_DESKTOP_SESSION, "SessionId")).getFirst()).value();
        String screenCast = (String) bus.call(SCREEN_CAST, "/org/gnome/Mutter/ScreenCast", SCREEN_CAST,
                "CreateSession", "a{sv}", List.of(Map.of("remote-desktop-session-id",
                        DBusVariant.ofString(sessionId)))).getFirst();
        String stream = (String) bus.call(SCREEN_CAST, screenCast, SCREEN_CAST + ".Session", "RecordMonitor",
                "sa{sv}", List.of(primaryConnector(bus), Map.of("cursor-mode",
                        new DBusVariant("u", CURSOR_EMBEDDED)))).getFirst();
        CompletableFuture<Void> streaming = new CompletableFuture<>();
        bus.hear(SCREEN_CAST_STREAM, "PipeWireStreamAdded", added -> {
            if (added.path().filter(stream::equals).isPresent()) {
                streaming.complete(null);
            }
        });
        bus.call(REMOTE_DESKTOP, session, REMOTE_DESKTOP_SESSION, "Start", "", List.of());
        streaming.get(STREAM_PATIENCE_SECONDS, TimeUnit.SECONDS);
        Map<?, ?> parameters = (Map<?, ?>) ((DBusVariant) bus.call(SCREEN_CAST, stream, PROPERTIES, "Get", "ss",
                List.of(SCREEN_CAST_STREAM, "Parameters")).getFirst()).value();
        List<?> size = (List<?>) ((DBusVariant) parameters.get("size")).value();
        return new MutterPointer(bus, session, stream, (Integer) size.get(0), (Integer) size.get(1));
    }

    private static String primaryConnector(DBusConnection bus) {
        List<Object> state = bus.call(DISPLAY_CONFIG, "/org/gnome/Mutter/DisplayConfig", DISPLAY_CONFIG,
                "GetCurrentState", "", List.of());
        for (Object each : (List<?>) state.get(2)) {
            List<?> logicalMonitor = (List<?>) each;
            if ((Boolean) logicalMonitor.get(PRIMARY_FIELD)) {
                List<?> firstMonitor = (List<?>) ((List<?>) logicalMonitor.get(MONITORS_FIELD)).getFirst();
                return (String) firstMonitor.getFirst();
            }
        }
        throw new IllegalStateException("Mutter names no primary monitor: " + ((List<?>) state.get(2)).size()
                + " logical monitors are on, so no banner can be shown or clicked");
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    void clickAt(double x, double y) {
        bus.call(REMOTE_DESKTOP, session, REMOTE_DESKTOP_SESSION, "NotifyPointerMotionAbsolute", "sdd",
                List.of(stream, x, y));
        bus.call(REMOTE_DESKTOP, session, REMOTE_DESKTOP_SESSION, "NotifyPointerButton", "ib",
                List.of(LEFT_BUTTON, true));
        bus.call(REMOTE_DESKTOP, session, REMOTE_DESKTOP_SESSION, "NotifyPointerButton", "ib",
                List.of(LEFT_BUTTON, false));
    }

    @Override
    public void close() {
        try {
            bus.call(REMOTE_DESKTOP, session, REMOTE_DESKTOP_SESSION, "Stop", "", List.of());
        } finally {
            bus.close();
        }
    }
}
