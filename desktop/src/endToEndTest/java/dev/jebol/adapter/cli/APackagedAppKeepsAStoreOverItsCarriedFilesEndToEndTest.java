package dev.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class APackagedAppKeepsAStoreOverItsCarriedFilesEndToEndTest {

    private static final String IDENTITY = "com.example.notes";

    private final Path shippedJar = Path.of(System.getProperty("jebol.fullJar"));
    private final Path javaHome = Path.of(System.getProperty("jebol.java25Home"));

    @TempDir
    Path scratch;

    private record Finished(int exitCode, String standardOutput, String standardError) {
    }

    private Path carried() throws IOException {
        Path carried = Files.createDirectories(scratch.resolve("installed/jebol-app"));
        Files.writeString(carried.resolve("data.txt"), "carried");
        Files.createDirectories(carried.resolve("start"));
        Files.writeString(carried.resolve("start/notes.reb"), """
                REBOL [title: "Notes"]
                print ["where:" what-dir]
                print ["read:" read/string %/data.txt]
                write %/data.txt "changed"
                write %/notes.txt "kept"
                print ["again:" read/string %/data.txt]
                print ["listed:" mold sort read %/]
                """);
        return carried;
    }

    private Map<String, String> storeEnvironment(Path dataHome) {
        return Map.of("XDG_DATA_HOME", dataHome.toString(),
                "HOME", scratch.resolve("home").toString(),
                "APPDATA", scratch.resolve("appdata").toString());
    }

    private Path storeOnThisSystem(Path dataHome) {
        return PackagedApp.storeFolder(IDENTITY, System.getProperty("os.name", ""), storeEnvironment(dataHome), "");
    }

    private Finished launch(Path carried, Path dataHome, String... rest) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(javaHome.resolve("bin/java").toString(), "-jar",
                shippedJar.toString(), "--packaged", IDENTITY, "--carried", carried.toString()));
        command.addAll(List.of(rest));
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.toFile());
        starting.environment().putAll(storeEnvironment(dataHome));
        Process running = starting.start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String errors = new String(running.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Finished(running.waitFor(), output, errors);
    }

    @Test
    @DisplayName("a packaged app starts from its entry, reads its carried files, and writes into a store of its own named by its identity")
    void aPackagedAppWritesIntoItsStore() throws Exception {
        Path carried = carried();
        Path dataHome = scratch.resolve("data");

        Finished finished = launch(carried, dataHome, "start/notes.reb");

        assertThat(finished.standardError()).isEmpty();
        assertThat(finished.exitCode()).isZero();
        assertThat(finished.standardOutput())
                .contains("where: /start/")
                .contains("read: carried")
                .contains("again: changed")
                .contains("listed: [%.rebol/ %data.txt %notes.txt %start/]");
        Path store = storeOnThisSystem(dataHome);
        assertThat(store.resolve("data.txt")).hasContent("changed");
        assertThat(store.resolve("notes.txt")).hasContent("kept");
    }

    @Test
    @DisplayName("an app of the machine's files starts in its carried folder, reads a file elsewhere once SECURE lets it, and keeps its own in its store")
    void anAppOfTheMachinesFilesFindsThem() throws Exception {
        Path carried = carried();
        Path elsewhere = Files.writeString(scratch.resolve("elsewhere.txt"), "found it");
        Files.writeString(carried.resolve("start/tool.reb"), """
                REBOL [title: "Tool"]
                there: to-rebol-file system/options/args/1
                refused: try [read/string there]
                print ["at first:" refused/id]
                secure (compose/deep [file [allow read] (system/options/data) allow])
                print ["then:" read/string there]
                print ["beside:" read/string %../data.txt]
                write system/options/data/kept.txt "kept"
                """);
        Path dataHome = scratch.resolve("data");

        Finished finished = launch(carried, dataHome, "--app-files", "machine", "start/tool.reb", elsewhere.toString());

        assertThat(finished.standardError()).isEmpty();
        assertThat(finished.standardOutput())
                .contains("at first: security")
                .contains("then: found it")
                .contains("beside: carried");
        assertThat(storeOnThisSystem(dataHome).resolve("kept.txt")).hasContent("kept");
    }

    @Test
    @DisplayName("an app of the machine's files typed as a command has the folder it is typed in, as a script run by jebol has")
    void aTypedCommandHasTheFolderItIsTypedIn() throws Exception {
        Path carried = carried();
        Files.writeString(scratch.resolve("todo.txt"), "to do");
        Files.writeString(carried.resolve("start/tool.reb"), """
                REBOL [title: "Tool"]
                print ["typed:" read/string join system/options/path to-rebol-file system/options/args/1]
                write join system/options/path %done.txt "done"
                print ["beside:" read/string %../data.txt]
                """);

        Finished finished = launch(carried, scratch.resolve("data"), "--app-files", "machine", "--app-started", "typed",
                "start/tool.reb", "todo.txt");

        assertThat(finished.standardError()).isEmpty();
        assertThat(finished.standardOutput()).contains("typed: to do").contains("beside: carried");
        assertThat(scratch.resolve("done.txt")).hasContent("done");
    }

    @Test
    @DisplayName("an app of the machine's files that a launcher starts is told its own folder, not the launcher's")
    void aLaunchedAppHasItsOwnFolder() throws Exception {
        Path carried = carried();
        Files.writeString(carried.resolve("start/tool.reb"), """
                REBOL [title: "Tool"]
                print ["path:" system/options/path]
                """);

        Finished finished = launch(carried, scratch.resolve("data"), "--app-files", "machine", "start/tool.reb");

        assertThat(finished.standardOutput()).contains("installed/jebol-app/");
    }

    @Test
    @DisplayName("the carried files are never changed, and the next launch finds what the last one wrote")
    void theCarriedFilesAreNeverChanged() throws Exception {
        Path carried = carried();
        Path dataHome = scratch.resolve("data");

        launch(carried, dataHome, "start/notes.reb");
        Finished second = launch(carried, dataHome, "start/notes.reb");

        assertThat(carried.resolve("data.txt")).hasContent("carried");
        assertThat(carried.resolve("notes.txt")).doesNotExist();
        assertThat(second.standardOutput()).contains("read: changed");
    }

    @Test
    @RunsOn(value = TestTarget.DESKTOP_MAC, because = "Application Support is the Mac's own place for an app's data")
    @DisplayName("on macOS the store is in ~/Library/Application Support, where a Mac keeps an app's data")
    void theStoreOnAMacIsInApplicationSupport() throws Exception {
        Finished finished = launch(carried(), scratch.resolve("data"), "start/notes.reb");

        assertThat(finished.exitCode()).isZero();
        assertThat(scratch.resolve("home/Library/Application Support/" + IDENTITY + "/notes.txt")).hasContent("kept");
    }

    @Test
    @RunsOn(value = TestTarget.DESKTOP_LINUX, because = "XDG_DATA_HOME and ~/.local/share are Linux's")
    @DisplayName("with no XDG_DATA_HOME, the store is in ~/.local/share")
    void theStoreDefaultsToLocalShare() throws Exception {
        Path carried = carried();
        List<String> command = List.of(javaHome.resolve("bin/java").toString(), "-jar", shippedJar.toString(),
                "--packaged", IDENTITY, "--carried", carried.toString(), "start/notes.reb");
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.toFile());
        starting.environment().remove("XDG_DATA_HOME");
        starting.environment().put("HOME", scratch.resolve("home").toString());
        Process running = starting.start();
        running.getOutputStream().close();
        running.getInputStream().readAllBytes();
        running.waitFor();

        assertThat(scratch.resolve("home/.local/share/" + IDENTITY + "/notes.txt")).hasContent("kept");
    }
}
