package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TheJebolCommandChoosesWhatRunsTest {

    @TempDir
    Path here;

    @ParameterizedTest(name = "jebol {0}")
    @ValueSource(strings = {"new", "open", "start-service", "run", "test", "package", "ai", "mcp", "manual",
            "describe-dialect", "compare-word", "version", "help", "set-breakpoint", "get-changes"})
    @DisplayName("a word of the dev tools goes to them")
    void givesTheDevToolsTheirWords(String word) {
        assertThat(JebolCommand.isForDevtools(here, List.of(word, "more"))).isTrue();
    }

    @ParameterizedTest(name = "jebol {0}")
    @ValueSource(strings = {"notes.reb", "my-app", "https://example.com/notes.reb", "--do", "-q", "--version", "--", "make"})
    @DisplayName("anything else goes to JEBOL, a switch and a web address included")
    void givesJebolTheRest(String first) {
        assertThat(JebolCommand.isForDevtools(here, List.of(first, "test"))).isFalse();
    }

    @Test
    @DisplayName("no argument at all is JEBOL's console")
    void opensTheConsole() {
        assertThat(JebolCommand.isForDevtools(here, List.of())).isFalse();
    }

    @Test
    @DisplayName("a file with a command's name is the script that runs")
    void runsAScriptWithACommandsName() throws IOException {
        Files.writeString(here.resolve("test"), "REBOL [] print 1");

        assertThat(JebolCommand.isForDevtools(here, List.of("test"))).isFalse();
        assertThat(JebolCommand.isForDevtools(here, List.of("run"))).isTrue();
    }

    @Test
    @DisplayName("an app's folder with a command's name is the app that runs, and any other folder is not")
    void runsAnAppWithACommandsName() throws IOException {
        Path folder = Files.createDirectory(here.resolve("package"));
        assertThat(JebolCommand.isForDevtools(here, List.of("package"))).isTrue();

        Files.writeString(folder.resolve("app.reb"), "title: {Package}");

        assertThat(JebolCommand.isForDevtools(here, List.of("package"))).isFalse();
    }

    @Test
    @DisplayName("every command the usage shows is one of the dev tools' words, and is shown as jebol's")
    void showsItsCommandsAsJebols() {
        String usage = DevtoolsCommand.describeUsage("jebol");

        assertThat(usage).startsWith("usage: jebol new folder").doesNotContain("jebol-devtools.jar");
        assertThat(usage.lines().map(String::strip).filter(line -> line.startsWith("jebol "))
                .map(line -> line.split(" ")[1]).filter(word -> !word.equals("service-request")))
                .hasSizeGreaterThan(8)
                .allSatisfy(word -> assertThat(JebolCommand.isForDevtools(here, List.of(word))).isTrue());
        assertThat(usage.lines().filter(line -> line.strip().startsWith("[")))
                .allSatisfy(line -> assertThat(line.indexOf('[')).isLessThan(40));
    }
}
