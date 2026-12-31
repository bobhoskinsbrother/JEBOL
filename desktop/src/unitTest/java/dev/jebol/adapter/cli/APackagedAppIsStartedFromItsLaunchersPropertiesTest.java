package dev.jebol.adapter.cli;

import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.GuiLook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;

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
    @DisplayName("a launcher's colour and look reach the app as --app-colour and --app-look, before the entry")
    void theColourAndLookReachTheApp() {
        Map<String, String> declared = new HashMap<>(LAUNCHED);
        declared.put("jebol.colour", "0.120.215");
        declared.put("jebol.look", "r3-2010");

        String[] started = PackagedApp.argumentsFrom(declared, new String[0]);

        assertThat(started).containsSubsequence("--app-colour", "0.120.215", "main.reb");
        assertThat(started).containsSubsequence("--app-look", "r3-2010", "main.reb");
        assertThat(PackagedApp.declaredAppFrom(started))
                .isEqualTo(new DeclaredApp(OptionalInt.of(0x0078D7), GuiLook.R3_2010));
    }

    @Test
    @DisplayName("a launcher that says the machine's files gives the app them, with --app-files machine; any other gives it its own")
    void theMachinesFilesReachTheApp() {
        Map<String, String> declared = new HashMap<>(LAUNCHED);
        declared.put("jebol.files", "machine");

        String[] started = PackagedApp.argumentsFrom(declared, new String[0]);

        assertThat(started).containsSubsequence("--app-files", "machine", "main.reb");
        assertThat(PackagedApp.readFrom(started).orElseThrow().hasMachineFiles()).isTrue();
        assertThat(PackagedApp.readFrom(PackagedApp.argumentsFrom(LAUNCHED, new String[0])).orElseThrow()
                .hasMachineFiles()).isFalse();
        assertThat(Repl.argumentsWithoutJebolOnlySwitches(new String[]{"--app-files", "machine", "main.reb"}))
                .containsExactly("main.reb");
    }

    @Test
    @DisplayName("a command that is typed says so with --app-started typed, and the app has the folder it is typed in; any other has its own")
    void aTypedCommandHasTheFolderItIsTypedIn() {
        Map<String, String> declared = new HashMap<>(LAUNCHED);
        declared.put("jebol.files", "machine");
        PackagedApp launched = PackagedApp.readFrom(PackagedApp.argumentsFrom(declared, new String[0])).orElseThrow();
        declared.put("jebol.started", "typed");
        String[] started = PackagedApp.argumentsFrom(declared, new String[0]);
        PackagedApp typed = PackagedApp.readFrom(started).orElseThrow();

        assertThat(started).containsSubsequence("--app-started", "typed", "main.reb");
        assertThat(typed.chooseStartingFolder("here")).isEqualTo("here");
        assertThat(launched.chooseStartingFolder("here")).isEqualTo(launched.carried().toString());
        assertThat(Repl.argumentsWithoutJebolOnlySwitches(new String[]{"--app-started", "typed", "main.reb"}))
                .containsExactly("main.reb");
    }

    @Test
    @DisplayName("an app registers with Windows as it starts, but a typed command does so only if it notifies")
    void aTypedCommandRegistersOnlyToNotify() {
        Map<String, String> properties = new HashMap<>(LAUNCHED);
        PackagedApp launched = PackagedApp.readFrom(PackagedApp.argumentsFrom(properties, new String[0])).orElseThrow();
        properties.put("jebol.started", "typed");
        PackagedApp typed = PackagedApp.readFrom(PackagedApp.argumentsFrom(properties, new String[0])).orElseThrow();

        assertThat(launched.isToRegister(properties)).isTrue();
        assertThat(typed.isToRegister(properties)).isFalse();
        properties.put("jebol.notifies", "true");
        assertThat(typed.isToRegister(properties)).isTrue();
    }

    @Test
    @DisplayName("with no colour or look given, the app has none and the material look")
    void withNeitherTheAppHasNoneAndMaterial() {
        String[] started = PackagedApp.argumentsFrom(LAUNCHED, new String[0]);

        assertThat(started).doesNotContain("--app-colour", "--app-look");
        assertThat(PackagedApp.declaredAppFrom(started)).isEqualTo(DeclaredApp.NONE);
    }

    @Test
    @DisplayName("--app-colour and --app-look are JEBOL's own switches, so the script is not given them")
    void theSwitchesAreJebolsOwn() {
        assertThat(Repl.argumentsWithoutJebolOnlySwitches(new String[]{
                "--app-colour", "0.120.215", "--app-look", "material", "main.reb"}))
                .containsExactly("main.reb");
    }

    @Test
    @DisplayName("without the launcher's properties, the arguments are JEBOL's command line as typed")
    void withoutThemTheCommandLineIsAsTyped() {
        assertThat(PackagedApp.argumentsFrom(Map.of(), new String[]{"script.reb", "x"}))
                .containsExactly("script.reb", "x");
    }
}
