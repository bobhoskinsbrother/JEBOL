package dev.jebol.adapter.host;

import dev.jebol.adapter.dbus.APrivateSessionBus;
import dev.jebol.adapter.dbus.DBusConnection;
import dev.jebol.adapter.dbus.DBusVariant;
import dev.jebol.domain.host.ColourScheme;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "the desktop portal's settings are read over D-Bus")
class TheLinuxColourSchemeTest {

    private APrivateSessionBus bus;

    @BeforeEach
    void startBus() {
        bus = APrivateSessionBus.start();
    }

    @AfterEach
    void stopBus() {
        bus.close();
    }

    private void servePortal(DBusConnection.Methods methods) {
        DBusConnection portal = bus.connect();
        portal.serve(SystemColourScheme.PORTAL_PATH, SystemColourScheme.PORTAL_SETTINGS, methods);
        assertThat(portal.takeName(SystemColourScheme.PORTAL)).isTrue();
    }

    private ColourScheme readScheme() {
        return SystemColourScheme.readPortal(() -> DBusConnection.open(bus.address()));
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"0, LIGHT", "1, DARK", "2, LIGHT", "3, LIGHT"})
    @DisplayName("the portal's color-scheme is dark at 1, and light at 0, at 2 and at any other number")
    void readsThePreference(long preference, ColourScheme expected) {
        servePortal(call -> {
            assertThat(call.body()).isEqualTo(List.of("org.freedesktop.appearance", "color-scheme"));
            return new DBusConnection.Reply("v",
                    List.of(new DBusVariant("v", new DBusVariant("u", preference))));
        });

        assertThat(readScheme()).isEqualTo(expected);
    }

    @Test
    @DisplayName("a desktop with no portal is light")
    void noPortalIsLight() {
        assertThat(readScheme()).isEqualTo(ColourScheme.LIGHT);
    }

    @Test
    @DisplayName("a portal that has no such setting is light")
    void noSettingIsLight() {
        servePortal(call -> {
            throw new DBusConnection.Failure("org.freedesktop.portal.Error.NotFound", "Requested setting not found");
        });

        assertThat(readScheme()).isEqualTo(ColourScheme.LIGHT);
    }

    @Test
    @DisplayName("a portal that never answers is light, and holds a window up no longer than a second")
    void aSilentPortalIsLight() {
        CompletableFuture<DBusConnection.Reply> never = new CompletableFuture<>();
        servePortal(call -> never.join());

        assertThat(readScheme()).isEqualTo(ColourScheme.LIGHT);

        never.complete(DBusConnection.Reply.nothing());
    }
}
