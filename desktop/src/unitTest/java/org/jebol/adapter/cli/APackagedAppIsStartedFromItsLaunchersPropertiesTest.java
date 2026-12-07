package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class APackagedAppIsStartedFromItsLaunchersPropertiesTest {

    private static final Map<String, String> LAUNCHED = Map.of(
            "jebol.packaged", "com.example.notes",
            "jebol.carried", "/opt/notes/jebol-app",
            "jebol.icon", "/opt/notes/jebol-app-icon.png",
            "jebol.entry", "main.reb");

    @Test
    @DisplayName("a launcher's properties start the packaged app from its entry, with a window")
    void startsThePackagedApp() {
        assertThat(PackagedApp.argumentsFrom(LAUNCHED, new String[0])).containsExactly(
                "--packaged", "com.example.notes", "--carried", "/opt/notes/jebol-app",
                "--icon", "/opt/notes/jebol-app-icon.png", "--screen=window", "main.reb");
    }

    @Test
    @DisplayName("an argument given to the launcher goes to the script, after the entry, and the app is still the packaged app")
    void anArgumentGoesToTheScript() {
        String[] started = PackagedApp.argumentsFrom(LAUNCHED, new String[]{"notes.txt"});

        assertThat(started).endsWith("main.reb", "notes.txt");
        assertThat(PackagedApp.readFrom(started).orElseThrow().carried())
                .isEqualTo(Path.of("/opt/notes/jebol-app").toAbsolutePath());
    }

    @Test
    @DisplayName("-Embedding, which Windows adds when a toast's click starts the app through COM, is not given to the script")
    void comsEmbeddingIsNotTheScripts() {
        String[] started = PackagedApp.argumentsFrom(LAUNCHED, new String[]{"-Embedding"});

        assertThat(started).endsWith("--screen=window", "main.reb");
    }

    @Test
    @DisplayName("--uninstall given to the launcher reaches the packaged app")
    void uninstallReachesThePackagedApp() {
        String[] started = PackagedApp.argumentsFrom(LAUNCHED, new String[]{"--uninstall"});

        assertThat(PackagedApp.readFrom(started).orElseThrow().isUninstalling()).isTrue();
    }

    @Test
    @DisplayName("a packaged service starts from its entry with no window")
    void aServiceHasNoWindow() {
        Map<String, String> service = Map.of(
                "jebol.packaged", "com.example.notes",
                "jebol.carried", "/opt/notes/jebol-app",
                "jebol.entry", "server.reb",
                "jebol.service", "true");

        assertThat(PackagedApp.argumentsFrom(service, new String[0]))
                .containsExactly("--packaged", "com.example.notes", "--carried", "/opt/notes/jebol-app", "server.reb");
    }

    @Test
    @DisplayName("a packaged service on Windows runs as the Windows service named for its identity; elsewhere, or an app, does not")
    void aWindowsServiceIsNamedForItsIdentity() {
        Map<String, String> service = Map.of(
                "jebol.packaged", "com.example.notes",
                "jebol.carried", "/opt/notes/jebol-app",
                "jebol.entry", "server.reb",
                "jebol.service", "true");

        assertThat(PackagedApp.windowsServiceName(service, "Windows 11")).contains("com.example.notes");
        assertThat(PackagedApp.windowsServiceName(service, "Linux")).isEmpty();
        assertThat(PackagedApp.windowsServiceName(LAUNCHED, "Windows 11")).isEmpty();
    }

    @Test
    @DisplayName("a packaged app's icon is optional")
    void theIconIsOptional() {
        Map<String, String> withoutIcon = Map.of(
                "jebol.packaged", "com.example.notes",
                "jebol.carried", "/opt/notes/jebol-app",
                "jebol.entry", "main.reb");

        assertThat(PackagedApp.argumentsFrom(withoutIcon, new String[0])).doesNotContain("--icon");
    }

    @Test
    @DisplayName("without the launcher's properties, the arguments are JEBOL's command line as typed")
    void withoutThemTheCommandLineIsAsTyped() {
        assertThat(PackagedApp.argumentsFrom(Map.of(), new String[]{"script.reb", "x"}))
                .containsExactly("script.reb", "x");
    }
}
