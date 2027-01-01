package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheJebolCommandIsJebolAndTheDevToolsEndToEndTest {

    private static final Path INSTALLED = Path.of(System.getProperty("jebol.commandFolder"));

    private record Ended(int status, String said) {
    }

    @TempDir
    Path here;

    @Test
    @DisplayName("a script runs as it does with JEBOL's own jar, with its arguments and its status")
    void runsAScript() throws IOException, InterruptedException {
        Files.writeString(here.resolve("notes.reb"), """
                REBOL [title: "Notes"]
                print [system/product mold system/options/args]
                quit/return 3
                """);

        Ended ended = jebol("", "notes.reb", "add", "two words");

        assertThat(ended.said()).contains("Bulk").contains("""
                ["add" "two words"]""");
        assertThat(ended.status()).isEqualTo(3);
    }

    @Test
    @DisplayName("with no argument it is the console")
    void isTheConsole() throws IOException, InterruptedException {
        assertThat(jebol("print 20 + 22\nquit\n").said()).contains("42");
    }

    @Test
    @DisplayName("R3's nine extensions are there to import")
    void findsTheExtensions() throws IOException, InterruptedException {
        Files.writeString(here.resolve("all.reb"), """
                REBOL []
                foreach name [blend2d blurhash brotli bzip2 deflate easing mathpresso zlib-ng zstd] [
                    print [name either attempt [import :name true] ["found"] ["missing"]]
                ]
                """);

        assertThat(jebol("", "all.reb").said().lines().filter(line -> line.endsWith("found"))).hasSize(9);
    }

    @Test
    @DisplayName("a script it starts with CALL finds JEBOL through the boot file, as with JEBOL's own jar")
    void startsItselfAgain() throws IOException, InterruptedException {
        Files.writeString(here.resolve("second.reb"), "REBOL [] print {the second one}");
        Files.writeString(here.resolve("first.reb"), """
                REBOL []
                said: copy ""
                call/shell/wait/output ajoin [to-local-file system/options/boot " second.reb"] said
                print said
                """);

        assertThat(jebol("", "first.reb").said()).contains("the second one");
    }

    @Test
    @DisplayName("it writes an app and says what to type next as jebol, and its tests pass")
    void writesAndTestsAnApp() throws IOException, InterruptedException {
        Ended written = jebol("", "new", "my-app", "--linux");

        assertThat(written.status()).as(written.said()).isZero();
        assertThat(written.said()).contains("jebol run", "jebol test").doesNotContain(".jar");

        Ended checked = jebol("", "package", "--check", "my-app");
        assertThat(checked.said()).contains("app.reb is ready to package.");
    }

    @Test
    @DisplayName("the file that connects an LLM names the command, which stays right when a package manager upgrades it")
    void connectsAnLlmByName() throws IOException, InterruptedException {
        jebol("", "new", "my-app", "--linux");

        Ended turnedOn = jebol("", "ai", "--on", "my-app");

        assertThat(turnedOn.status()).as(turnedOn.said()).isZero();
        assertThat(here.resolve("my-app/.mcp.json")).content().contains("""
                "command": "jebol",""").doesNotContain(".jar");
    }

    @Test
    @DisplayName("--help is JEBOL's own, and then the commands")
    void listsTheCommandsAfterTheSwitches() throws IOException, InterruptedException {
        Ended helped = jebol("", "--help");

        assertThat(helped.status()).isZero();
        assertThat(helped.said()).containsSubsequence("Standard options", "--script file", "jebol new folder",
                "jebol run", "jebol package");
    }

    @Test
    @DisplayName("what the dev tools refuse has their status, and an unknown word is a script that is not there")
    void refusesAsEachDoes() throws IOException, InterruptedException {
        Ended noApp = jebol("", "run");
        Ended unknown = jebol("", "make");

        assertThat(noApp.status()).isEqualTo(1);
        assertThat(noApp.said()).contains("there is no app.reb in");
        assertThat(unknown.status()).isNotZero();
        assertThat(unknown.said()).contains("script not found");
    }

    private Ended jebol(String typed, String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED", "-cp",
                INSTALLED.resolve("jebol.jar") + System.getProperty("path.separator")
                        + INSTALLED.resolve("jebol-devtools.jar"),
                "dev.jebol.devtools.JebolCommandLauncher"));
        command.addAll(List.of(arguments));
        Process started = new ProcessBuilder(command).directory(here.toFile()).redirectErrorStream(true).start();
        try (var keyboard = started.getOutputStream()) {
            keyboard.write(typed.getBytes(StandardCharsets.UTF_8));
        }
        String said = new String(started.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(started.waitFor(), said);
    }
}
