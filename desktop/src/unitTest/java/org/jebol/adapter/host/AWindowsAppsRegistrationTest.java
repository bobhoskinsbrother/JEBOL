package org.jebol.adapter.host;

import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.jebol.testing.TestTarget.DESKTOP_MAC;

class AWindowsAppsRegistrationTest {

    private static final Path LAUNCHER = Path.of("C:/Users/u/Apps/Notes/Notes.exe");
    private static final Path ICON = Path.of("C:/Users/u/Apps/Notes/app/icon.png");
    private static final String NOTES_ACTIVATOR = "{23D03534-D7A4-36E8-A4A0-D957122EDB8F}";

    private static WindowsAppRegistration notes(Optional<Path> icon) {
        return WindowsAppRegistration.of("org.jebol.example.notes", "Notes", LAUNCHER, icon);
    }

    @Test
    @DisplayName("the app's AppUserModelID names it, wears its icon and points at its activator")
    void namesTheAppItsIconAndItsActivator() {
        assertThat(notes(Optional.of(ICON)).values()).containsExactly(
                new RegistryValue("Software\\Classes\\AppUserModelId\\org.jebol.example.notes", "DisplayName", "Notes"),
                new RegistryValue("Software\\Classes\\AppUserModelId\\org.jebol.example.notes", "IconUri", ICON.toString()),
                new RegistryValue("Software\\Classes\\AppUserModelId\\org.jebol.example.notes", "CustomActivator", NOTES_ACTIVATOR),
                new RegistryValue("Software\\Classes\\CLSID\\" + NOTES_ACTIVATOR + "\\LocalServer32", "",
                        "\"" + LAUNCHER + "\""));
    }

    @Test
    @DisplayName("an app given no icon registers none, and Windows falls back to the launcher's own")
    void registersNoIconWhenGivenNone() {
        assertThat(notes(Optional.empty()).values()).extracting(RegistryValue::name)
                .containsExactly("DisplayName", "CustomActivator", "");
    }

    @Test
    @DisplayName("the activator is the same on every start and every machine, a GUID made from the identity")
    void theActivatorIsMadeFromTheIdentity() {
        assertThat(WindowsAppRegistration.activatorFor("org.jebol.example.notes")).isEqualTo(NOTES_ACTIVATOR);
        assertThat(UUID.fromString(NOTES_ACTIVATOR.substring(1, NOTES_ACTIVATOR.length() - 1))).isNotNull();
    }

    @Test
    @DisplayName("two apps never share an activator")
    void twoAppsHaveTwoActivators() {
        assertThat(WindowsAppRegistration.activatorFor("com.example.notes"))
                .isEqualTo("{2ABA5B27-1579-3212-8A31-60A7C5F45815}")
                .isNotEqualTo(NOTES_ACTIVATOR);
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "it checks that a system without a registry registers nothing")
    @DisplayName("elsewhere there is no registry, and registering or uninstalling does nothing")
    void doesNothingElsewhere() {
        assertThat(notes(Optional.of(ICON)).register()).isFalse();
        assertThat(notes(Optional.of(ICON)).uninstall()).isFalse();
    }

    @Test
    @DisplayName("uninstalling removes the AppUserModelID's key and the activator's, and nothing above them")
    void uninstallingRemovesBothKeys() {
        assertThat(notes(Optional.of(ICON)).keysToRemove()).containsExactly(
                "Software\\Classes\\AppUserModelId\\org.jebol.example.notes",
                "Software\\Classes\\CLSID\\" + NOTES_ACTIVATOR);
    }
}
