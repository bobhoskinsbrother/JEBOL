package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TheDevtoolsCommandDoesWhatItIsToldTest {

    private final ByteArrayOutputStream said = new ByteArrayOutputStream();
    private final ByteArrayOutputStream refused = new ByteArrayOutputStream();

    @TempDir
    Path here;

    private int run(String... arguments) {
        return new DevtoolsCommand(here, new PrintStream(said, true, StandardCharsets.UTF_8),
                new PrintStream(refused, true, StandardCharsets.UTF_8)).run(List.of(arguments));
    }

    private String readRefusal() {
        return refused.toString(StandardCharsets.UTF_8);
    }

    private List<String> platformsIn(String app) {
        return Arrays.stream(Platform.values()).map(Platform::folder)
                .filter(folder -> Files.isDirectory(here.resolve(app).resolve(folder))).toList();
    }

    @ParameterizedTest(name = "new notes {0}")
    @CsvSource({
            "--desktop --android, android linux macos windows",
            "--linux, linux",
            "--mac, macos",
            "--windows, windows",
            "--web --ios, web ios",
            "'', web android ios linux macos windows",
    })
    @DisplayName("new writes the app for the platforms named, and for every one when none is")
    void newTakesPlatforms(String options, String folders) {
        String[] words = ("new notes " + options).strip().split(" ");

        assertThat(run(words)).isZero();

        assertThat(platformsIn("notes")).containsExactlyInAnyOrder(folders.split(" "));
        assertThat(said.toString(StandardCharsets.UTF_8)).contains("Wrote Notes in " + here.resolve("notes"));
    }

    @Test
    @DisplayName("new takes a title and an id, each after its option or joined to it")
    void newTakesNames() throws IOException {
        assertThat(run("new", "--title", "My Notes", "--id=org.ada.notes", "notes")).isZero();

        assertThat(Files.readString(here.resolve("notes/app.reb"))).contains("My Notes").contains("org.ada.notes");
    }

    @Test
    @DisplayName("a package check reads the same metadata as packaging without making files")
    void checksPackageMetadataWithoutMakingFiles() throws IOException {
        assertThat(run("new", "notes", "--web")).isZero();
        said.reset();

        assertThat(run("package", "--check", "notes")).isZero();
        assertThat(said.toString(StandardCharsets.UTF_8)).contains("app.reb is ready to package.");
        assertThat(here.resolve("notes/build")).doesNotExist();

        Files.writeString(here.resolve("notes/app.reb"), "[]");

        assertThat(run("package", "--check", "notes")).isEqualTo(1);
        assertThat(readRefusal()).contains("app.reb is not right", "title", "version");
        assertThat(here.resolve("notes/build")).doesNotExist();
    }

    @Test
    @DisplayName("manual prints every page of the guide, or the one that is named")
    void printsTheManual() {
        assertThat(run("manual", "language/dialects")).isZero();
        assertThat(said.toString(StandardCharsets.UTF_8)).startsWith("# Writing a dialect")
                .doesNotContain("# Running scripts");

        said.reset();
        assertThat(run("manual")).isZero();
        assertThat(said.toString(StandardCharsets.UTF_8))
                .contains("# Writing a dialect", "# Running scripts", "  debugging/llm  Starting with an LLM");
    }

    @Test
    @DisplayName("manual says which pages there are when it has not the one named")
    void namesThePagesOfTheManual() {
        assertThat(run("manual", "nowhere")).isEqualTo(1);

        assertThat(readRefusal()).contains("the manual has no page nowhere", "language/dialects");
    }

    @Test
    @DisplayName("new with no folder says to name one")
    void newNeedsAFolder() {
        assertThat(run("new", "--web")).isEqualTo(1);

        assertThat(readRefusal()).contains("name the folder to write the app in");
    }

    @ParameterizedTest(name = "jebol-devtools.jar {0}")
    @CsvSource({
            "'', usage: java -jar jebol-devtools.jar new",
            "make, usage: java -jar jebol-devtools.jar new",
            "new notes --amiga, there is no --amiga here",
            "new notes --title, --title needs a value after it",
            "new my notes, one folder at a time",
            "run, there is no app.reb in",
            "package --web, there is no app.reb in",
            "test --within soon, '--within takes a whole number of seconds, not soon'",
    })
    @DisplayName("what it cannot do is refused in a sentence, and nothing is written")
    void refusesInWords(String options, String why) throws IOException {
        assertThat(run(options.isEmpty() ? new String[0] : options.split(" "))).isEqualTo(1);

        assertThat(readRefusal()).contains(why);
        try (var inside = Files.list(here)) {
            assertThat(inside).isEmpty();
        }
    }

    @Test
    @DisplayName("ai turns an LLM's tools on for an app, writes the file that connects it, says what is chosen, and turns them off")
    void choosesForAnLlm() throws IOException {
        ATestApp.smallestIn(here);

        assertThat(run("ai")).isZero();
        assertThat(run("ai", "--on", "--only", "run,use")).as(readRefusal()).isZero();
        assertThat(here.resolve(".mcp.json")).content().contains("mcp");
        assertThat(run("ai", "--off")).isZero();

        assertThat(said.toString(StandardCharsets.UTF_8).lines()).containsExactly(
                "Nothing is chosen for this app. While the dev tools' service runs, an LLM may not work on it."
                        + " Otherwise one that you connect may use every tool. Choose with ai --on or ai --off.",
                "AI is on for this app. The LLM's tools are on for: run, use.",
                "AI is off for this app.");
        assertThat(Files.readString(here.resolve(".jebol/ai.json"))).contains("false", "run", "use");
    }

    @ParameterizedTest(name = "jebol-devtools.jar ai {0}")
    @CsvSource({
            "--on --only fly, there is no fly to turn on",
            "--on --off, --on",
            "--only run, --on",
    })
    @DisplayName("ai refuses what it cannot turn on, and writes nothing")
    void refusesToTurnOnWhatIsNotThere(String options, String why) {
        ATestApp.smallestIn(here);

        assertThat(run(("ai " + options).split(" "))).isEqualTo(1);

        assertThat(readRefusal()).contains(why);
        assertThat(here.resolve(".jebol")).doesNotExist();
    }

    @Test
    @DisplayName("ai turns off settings that cannot be read")
    void turnsOffWhatItCannotRead() throws IOException {
        ATestApp.smallestIn(here);
        Files.createDirectories(here.resolve(".jebol"));
        Files.writeString(here.resolve(".jebol/ai.json"), "{");

        assertThat(run("ai")).isZero();
        assertThat(run("ai", "--off")).isZero();

        assertThat(said.toString(StandardCharsets.UTF_8)).contains("nothing is allowed", "AI is off for this app.");
    }

    @Test
    @DisplayName("run refuses two places at once before anything is made")
    void runsInOnePlace() {
        ATestApp.smallestIn(here);

        assertThat(run("run", "--web", "--android")).isEqualTo(1);

        assertThat(readRefusal()).contains("--web and --android each name one");
        assertThat(here.resolve("build")).doesNotExist();
    }

    @Test
    @DisplayName("package --brew names every field it needs that app.reb has not, and makes nothing")
    void homebrewNeedsItsFields() {
        ATestApp.smallestIn(here);

        assertThat(run("package", "--brew")).isEqualTo(1);

        assertThat(readRefusal()).contains("Homebrew", "command: notes", "downloads: https://",
                "website: https://");
        assertThat(here.resolve("build")).doesNotExist();
    }

    @Test
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC}, because = "Windows can make it")
    @DisplayName("package --winget says that it is made only on Windows")
    void wingetNeedsWindows() {
        ATestApp.smallestIn(here);

        assertThat(run("package", "--winget")).isEqualTo(1);

        assertThat(readRefusal()).contains("made only on Windows");
        assertThat(here.resolve("build")).doesNotExist();
    }

    @Test
    @RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "it is refused for another reason elsewhere")
    @DisplayName("package --winget says every field app.reb lacks for it, and makes nothing")
    void wingetNeedsItsFields() {
        ATestApp.smallestIn(here);

        assertThat(run("package", "--winget")).isEqualTo(1);

        assertThat(readRefusal()).contains("WinGet", "command: notes", "downloads: https://", "licence: {MIT}");
        assertThat(here.resolve("build")).doesNotExist();
    }

    @Test
    @DisplayName("package --apt says every field app.reb lacks for it, and makes nothing")
    void aptNeedsItsFields() {
        ATestApp.smallestIn(here);

        assertThat(run("package", "--apt")).isEqualTo(1);

        assertThat(readRefusal()).contains("APT", "command: notes", "repository: https://").doesNotContain("downloads:");
        assertThat(here.resolve("build")).doesNotExist();
    }

    @Test
    @DisplayName("package makes a site in the app's build folder, from the folder it is run in or one that is named")
    void packagesASite() {
        ATestApp.smallestIn(here.resolve("notes"));

        assertThat(run("package", "--web", "notes")).as(readRefusal()).isZero();

        assertThat(here.resolve("notes/build/jebol/web/site/index.html")).isRegularFile();
    }
}
