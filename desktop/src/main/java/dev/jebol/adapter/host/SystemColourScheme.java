package dev.jebol.adapter.host;

import dev.jebol.adapter.dbus.DBusConnection;
import dev.jebol.adapter.dbus.DBusVariant;
import dev.jebol.domain.host.ColourScheme;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class SystemColourScheme {

    public static final String PORTAL = "org.freedesktop.portal.Desktop";
    public static final String PORTAL_PATH = "/org/freedesktop/portal/desktop";
    public static final String PORTAL_SETTINGS = "org.freedesktop.portal.Settings";
    static final String WINDOWS_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize";
    static final String WINDOWS_NAME = "AppsUseLightTheme";
    private static final String APPEARANCE = "org.freedesktop.appearance";
    private static final String APPEARANCE_KEY = "color-scheme";
    private static final long PREFERS_DARK = 1;
    private static final int DARK_ON_WINDOWS = 0;
    private static final String MAC_KEY = "AppleInterfaceStyle";
    private static final String DARK_ON_A_MAC = "Dark";
    private static final int LONGEST_MILLISECONDS = 1_000;

    private SystemColourScheme() {
    }

    static ColourScheme read(DesktopSystem system, Map<String, String> environment) {
        return switch (system) {
            case WINDOWS -> fromWindows(WindowsRegistry.readNumber(WINDOWS_KEY, WINDOWS_NAME));
            case MACOS -> fromMac(readMacStyle());
            case X11 -> DBusConnection.sessionBusAddress(environment)
                    .map(address -> readPortal(() -> DBusConnection.open(address)))
                    .orElse(ColourScheme.LIGHT);
        };
    }

    static ColourScheme fromWindows(Optional<Integer> usesLightTheme) {
        return ColourScheme.fromDarkness(usesLightTheme.filter(light -> light == DARK_ON_WINDOWS).isPresent());
    }

    static ColourScheme fromMac(String interfaceStyle) {
        return ColourScheme.fromDarkness(interfaceStyle.equals(DARK_ON_A_MAC));
    }

    private static String readMacStyle() {
        try {
            ObjC objC = new ObjC(List.of("Foundation"));
            return objC.read(objC.send(objC.send(objC.type("NSUserDefaults"), "standardUserDefaults"),
                    "stringForKey:", objC.string(MAC_KEY)));
        } catch (RuntimeException unreadable) {
            return "";
        }
    }

    public static ColourScheme readPortal(Supplier<DBusConnection> sessionBus) {
        return CompletableFuture.supplyAsync(() -> askPortal(sessionBus))
                .completeOnTimeout(ColourScheme.LIGHT, LONGEST_MILLISECONDS, TimeUnit.MILLISECONDS)
                .join();
    }

    private static ColourScheme askPortal(Supplier<DBusConnection> sessionBus) {
        try (DBusConnection bus = sessionBus.get()) {
            List<Object> answer = bus.call(PORTAL, PORTAL_PATH, PORTAL_SETTINGS, "Read", "ss",
                    List.of(APPEARANCE, APPEARANCE_KEY));
            return ColourScheme.fromDarkness(unwrap(answer.getFirst()) instanceof Number preference
                    && preference.longValue() == PREFERS_DARK);
        } catch (RuntimeException unanswered) {
            return ColourScheme.LIGHT;
        }
    }

    private static Object unwrap(Object value) {
        return value instanceof DBusVariant(String signature, Object held) ? unwrap(held) : value;
    }
}
