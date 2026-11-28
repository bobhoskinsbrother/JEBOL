package org.jebol.adapter.host;

import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.TestTarget.DESKTOP_WINDOWS;

@RunsOn(value = DESKTOP_WINDOWS, because = "it writes and reads back Windows' own registry")
class AWindowsAppRegistersItselfInTheRegistryTest {

    private final String identity = "org.jebol.test.registration." + UUID.randomUUID();
    private final String neighbour = "Software\\Classes\\AppUserModelId\\org.jebol.test.neighbour." + UUID.randomUUID();
    private final Path launcher = Path.of("C:/jebol-ci/try/Notes/Notes.exe");
    private final Path icon = Path.of("C:/jebol-ci/try/Notes/app/icon.png");

    private WindowsAppRegistration app(Path from) {
        return WindowsAppRegistration.of(identity, "Notes", from, Optional.of(icon));
    }

    @AfterEach
    void leaveNothingBehind() {
        app(launcher).keysToRemove().forEach(WindowsRegistry::deleteTree);
        WindowsRegistry.deleteTree(neighbour);
    }

    private static void assertRegistered(WindowsAppRegistration registered) {
        for (RegistryValue value : registered.values()) {
            assertThat(WindowsRegistry.read(value.key(), value.name())).as(value.toString()).contains(value.data());
        }
    }

    @Test
    @DisplayName("registering writes the AppUserModelID and its activator under HKEY_CURRENT_USER, as they were made")
    void writesEveryValue() {
        assertThat(app(launcher).register()).isTrue();

        assertRegistered(app(launcher));
    }

    @Test
    @DisplayName("registering again, as every start does, leaves the same values")
    void registeringAgainChangesNothing() {
        app(launcher).register();

        assertThat(app(launcher).register()).isTrue();

        assertRegistered(app(launcher));
    }

    @Test
    @DisplayName("a portable app that has moved points its activator at where it is now")
    void aMovedAppIsRepointed() {
        app(launcher).register();
        Path moved = Path.of("D:/elsewhere/Notes/Notes.exe");

        app(moved).register();

        assertRegistered(app(moved));
    }

    @Test
    @DisplayName("uninstalling removes both keys and leaves another app's beside them")
    void uninstallingRemovesOnlyTheAppsOwn() {
        WindowsRegistry.write(new RegistryValue(neighbour, "DisplayName", "Another app"));
        app(launcher).register();

        assertThat(app(launcher).uninstall()).isTrue();

        app(launcher).keysToRemove().forEach(key -> assertThat(WindowsRegistry.exists(key)).as(key).isFalse());
        assertThat(WindowsRegistry.read(neighbour, "DisplayName")).contains("Another app");
    }
}
