package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;
import static dev.jebol.devtools.llm.AnLlmsProgram.WITHOUT_HANDSHAKE;

@Timeout(300)
class AnLlmChangesAnAppThatIsRunningEndToEndTest {

    private static final Message NOTHING = Message.empty();
    private static final Message AT_LENGTH = Message.empty().with("wait", 60);
    private static final Message UNTIL_READY = AT_LENGTH.with("until", "ready");
    private static final String COUNTING = """
            Rebol [title: "Notes"]
            count: 0
            add-to-count: func [amount [integer!]] [
                count: count + amount
                print ["count is" count]
            ]
            add-to-count 5
            add-to-count 7
            print "ready"
            forever [wait 1]
            """;

    @TempDir
    Path scratch;

    private AnAppAnLlmWorksOn app;
    private AnLlmsProgram llm;

    @BeforeEach
    void connect() throws Exception {
        app = AnAppAnLlmWorksOn.madeIn(scratch, "--desktop", COUNTING);
        llm = app.llm();
    }

    @AfterEach
    void disconnect() throws IOException {
        app.close();
    }

    private void save(String name, String contents) throws IOException {
        app.save(name, contents);
    }

    private static Message given(String name, Object value) {
        return NOTHING.with(name, value);
    }

    @Test
    @DisplayName("a saved file changes the app, and the answer asked for at once is about the app as it is now")
    void seesWhatASaveDid() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(llm.use("run_app", UNTIL_READY))
                .contains("Run 1 is going on", "count is 5\ncount is 12\nready");

        save("main.reb", COUNTING.replace("add-to-count 7", "add-to-count 8"));
        assertThat(llm.use("check_app", UNTIL_READY))
                .contains("Run 2 is going on", "count is 5\ncount is 13\nready").doesNotContain("count is 12");

        save("main.reb", COUNTING + "]");
        assertThat(llm.use("check_app", AT_LENGTH)).contains("main.reb does not load:", "Syntax",
                "Run 2 is going on, waiting for something to happen, with the files from before.");

        save("main.reb", """
                Rebol [title: "Notes"]
                print "bye"
                quit/return 3
                """);
        assertThat(llm.use("check_app", AT_LENGTH)).contains("Run 3 has ended. The app quit with status 3.", "bye");
        assertThat(llm.use("stop_app")).contains("The app is stopped.");
        assertThat(llm.failureOf("check_app", NOTHING)).contains("run_app");
    }

    @Test
    @DisplayName("an error stops the app where it happens, and the answer has the line, the calls and the words")
    void stopsAtAnError() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("main.reb", COUNTING.replace("count + amount", "count + amuont"));

        String stopped = llm.use("run_app", AT_LENGTH);

        assertThat(stopped).contains("Run 1 is stopped at main.reb line 4 by an error", "amuont",
                "> 4     count: count + amuont", "add-to-count", "main.reb line 7", "amount = 5", "count = 0");

        save("main.reb", COUNTING);
        assertThat(llm.use("check_app", UNTIL_READY)).contains("Run 2 is going on", "count is 12");
    }

    @Test
    @DisplayName("an app that does not load when it is started is told with why, and a save that mends it starts it")
    void startsAnAppThatDoesNotLoad() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("main.reb", COUNTING + "]");

        assertThat(llm.use("run_app", AT_LENGTH)).contains("Run 1 is stopped", "main.reb does not load:", "missing");
        assertThat(llm.failureOf("test_app", AT_LENGTH)).contains("main.reb does not load:");
        assertThat(llm.failureOf("use_app", AT_LENGTH.with("steps", "click 10x10"))).contains("main.reb does not load:");
        assertThat(llm.failureOf("see_app", NOTHING)).contains("main.reb does not load:");
        assertThat(llm.failureOf("look", NOTHING)).contains("none of the app's code has run");
        assertThat(llm.use("evaluate", given("code", "1 + 1"))).contains("2");

        save("main.reb", COUNTING);
        assertThat(llm.use("check_app", UNTIL_READY)).contains("Run 2 is going on", "count is 12");
    }

    @Test
    @DisplayName("an app that ends before its tests can use it fails them, and is told to have ended")
    void testsAnAppThatEnds() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("main.reb", """
                Rebol [title: "Notes"]
                print "bye"
                """);
        llm.use("run_app", AT_LENGTH);

        assertThat(llm.use("test_app", AT_LENGTH)).contains("0 passed, 1 failed", "FAILED tests/first.reb",
                "The app has ended.").doesNotContain("the app has ended:");
        assertThat(llm.failureOf("see_app", NOTHING)).contains("The app has ended.");
    }

    @Test
    @DisplayName("what evaluate sets in the app is there for use_app, and gone for the tests, which start the app afresh")
    void startsAfreshForItsTests() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("main.reb", COUNTING.replace("forever [wait 1]", "wait none"));
        save("tests/first.reb", """
                Rebol []
                test "the count is what the script made it" [expect [count = 12] add-to-count 1]
                test "the test before went on into this one" [expect [count = 13]]
                """);
        llm.use("run_app", AT_LENGTH);
        llm.use("evaluate", given("code", "count: 100  showing: {Bob}").with("in", "app"));

        assertThat(llm.use("use_app", AT_LENGTH.with("steps", "expect [all [count = 100 showing = {Bob}]]")))
                .contains("Done in");
        assertThat(llm.use("test_app", AT_LENGTH)).contains("2 passed, 0 failed");
        assertThat(llm.use("evaluate", given("code", "reduce [count value? 'showing]").with("in", "app")))
                .contains("[13 #(false)]");
    }

    @Test
    @DisplayName("tests whose time runs out are not told as failed, and the answer says how to give them more")
    void saysThatTheTimeForTestsRanOut() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("main.reb", COUNTING.replace("forever [wait 1]", "wait none"));
        save("tests/first.reb", """
                Rebol []
                test "one that is quick" [expect [count = 12]]
                test "one that is slow" [expect/within [count = 0] 60]
                test "one after it" [expect [count = 12]]
                """);
        llm.use("run_app", AT_LENGTH);

        assertThat(llm.use("test_app", given("wait", 4))).contains("1 passed, 0 failed, 2 not run", """
                The 4 seconds for the tests ran out in tests/first.reb "one that is slow".""",
                "Give wait more seconds, or name a file or a test to run fewer.");
    }

    @Test
    @DisplayName("an app with no tests is told what one looks like")
    void tellsWhatATestLooksLike() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        llm.use("run_app", UNTIL_READY);
        Files.delete(app.folder().resolve("tests/first.reb"));

        assertThat(llm.failureOf("test_app", AT_LENGTH)).contains("the app has no tests", "tests/first.reb",
                "fill entry");
    }

    @Test
    @DisplayName("the app is stopped at a line, looked into, changed and let go on, and a save keeps the breakpoint")
    void debugs() throws Exception {
        llm.sayingItsVersionEachTime(WITHOUT_HANDSHAKE);
        assertThat(llm.use("set_breakpoint", given("file", "main.reb").with("line", 4)
                .with("condition", "amount = 7"))).contains("main.reb line 4");

        assertThat(llm.use("run_app", AT_LENGTH)).contains("Run 1 is stopped at main.reb line 4 by a breakpoint",
                "count is 5", "amount = 7", "count = 5");
        assertThat(llm.use("look", given("value", "reduce [amount count]"))).contains("[7 5]", "1 = 7", "2 = 5");
        assertThat(llm.use("evaluate", given("code", "set 'unnamed 1"))).contains("1");
        assertThat(llm.use("look", given("call", 2))).contains("main.reb line 8", "count = 5")
                .doesNotContain("unnamed");
        assertThat(llm.use("evaluate", given("code", "count: 100"))).contains("100");
        assertThat(llm.use("resume", AT_LENGTH.with("how", "over")))
                .contains("Run 1 is stopped at main.reb line 5 by a step");
        assertThat(llm.use("resume", UNTIL_READY.with("how", "on")))
                .contains("Run 1 is going on", "count is 107\nready");
        assertThat(llm.failureOf("look", NOTHING)).contains("not stopped");

        save("main.reb", COUNTING.replace("count: 0", "count: 1"));
        assertThat(llm.use("check_app", AT_LENGTH)).contains("Run 2 is stopped at main.reb line 4", "count = 6");
        assertThat(llm.use("clear_breakpoints")).contains("no breakpoints");
        assertThat(llm.use("resume", UNTIL_READY.with("how", "on"))).contains("count is 13\nready");
    }

    @Test
    @DisplayName("an app that waits for its user is answered for at once, looked into as it runs, and paused where it waits")
    void looksIntoAnAppThatWaits() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("main.reb", COUNTING.replace("forever [wait 1]", "wait none"));
        String waiting = "Run 1 is going on, waiting for something to happen.";

        assertThat(llm.use("run_app", AT_LENGTH)).contains(waiting, "count is 12\nready");
        assertThat(llm.use("check_app", AT_LENGTH)).contains(waiting, "Nothing was printed.");
        assertThat(llm.use("evaluate", given("code", "add-to-count 1").with("in", "app"))).contains("count is 13");
        assertThat(llm.use("evaluate", given("code", "value? 'add-to-count"))).contains("== #(false)");
        assertThat(llm.use("check_app", AT_LENGTH)).contains(waiting);

        assertThat(llm.use("resume", given("how", "pause")))
                .contains("Run 1 is stopped at main.reb line 10 because it was paused", "count = 13");
        assertThat(llm.use("resume", AT_LENGTH.with("how", "on"))).contains(waiting);

        save("main.reb", COUNTING.replace("forever [wait 1]", "wait none") + "]");
        assertThat(llm.use("check_app", AT_LENGTH)).contains("main.reb does not load:",
                "Run 1 is going on, waiting for something to happen, with the files from before.");
    }

    @Test
    @DisplayName("code is run in a session that keeps its words, and one that does not end costs only the session")
    void asksTheLanguage() {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(llm.use("evaluate", given("code", "tax: func [n] [n * 2]  tax 21"))).contains("42");
        assertThat(llm.use("evaluate", given("code", "print {seen} tax 4"))).contains("seen\n", "8");
        assertThat(llm.failureOf("evaluate", given("code", "tax {a}")))
                .contains("cannot use multiply: on #(string!) value");
        assertThat(llm.failureOf("evaluate", given("code", "tax ["))).contains("missing \"]\"");

        assertThat(llm.failureOf("evaluate", given("code", "forever []").with("wait", 1)))
                .contains("did not finish in 1 second", "words");
        assertThat(llm.failureOf("evaluate", given("code", "tax 1"))).contains("tax has no value");
        assertThat(llm.use("evaluate", given("code", "1 + 1"))).contains("2");
    }

    @Test
    @DisplayName("an app is made and packaged, never over one that is there, and only where that is allowed")
    void makesAndPackagesAnApp() throws IOException {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        Path made = app.folder().resolve("notes");

        assertThat(llm.use("new_app", given("folder", "notes").with("title", "My Notes").with("platforms", "web")))
                .contains("Wrote My Notes in", "ai --on");
        assertThat(made.resolve("app.reb")).content().contains("My Notes");
        assertThat(made.resolve("web")).isDirectory();
        assertThat(made.resolve("linux")).doesNotExist();
        assertThat(llm.failureOf("new_app", given("folder", "notes"))).contains("notes");

        assertThat(llm.use("package_app", given("folder", "notes"))).contains("made the site in");
        assertThat(llm.failureOf("package_app", given("folder", "notes").with("platforms", "amiga")))
                .contains("there is no --amiga here");

        save(".jebol-ai", """
                {"on":true,"allowed":["run"]}""");
        Files.createDirectories(app.folder().resolve(".jebol"));
        Files.move(app.folder().resolve(".jebol-ai"), app.folder().resolve(".jebol/ai.json"));
        assertThat(llm.failureOf("new_app", given("folder", "more")))
                .contains("making and packaging apps is turned off");
        assertThat(app.folder().resolve("more")).doesNotExist();
    }

    @Test
    @DisplayName("a script that is not trusted is run with only what the call gives it, and all it asked for is told")
    void runsAScriptWithOnlyWhatItIsGiven() throws IOException {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
        save("asking.reb", """
                Rebol [title: "Asking"]
                print "begun"
                try [call "echo a"]
                now
                read/string %main.reb
                """);
        Message script = given("script", "asking.reb");

        assertThat(llm.use("run_script", script)).contains("It failed", "clock is not granted", "begun",
                "It was refused: processes, clock.", "It may ask for more after that.");
        assertThat(llm.use("run_script", script.with("give", "clock, read"))).contains("It finished.", "add-to-count",
                "It used: clock, files.", "It was refused: processes.").doesNotContain("It may ask for more");

        assertThat(llm.use("run_script", given("code", "1 + 1"))).contains("It finished.", "== 2",
                "It asked for nothing.");
        assertThat(llm.use("run_script", given("code", "print {begun} forever []").with("wait", 1)))
                .contains("It was stopped after 1 second", "begun");
        assertThat(llm.failureOf("run_script", given("code", "1").with("give", "processes")))
                .contains("processes cannot be given");
        assertThat(llm.failureOf("run_script", NOTHING)).contains("script or code");
        assertThat(llm.failureOf("run_script", given("script", "absent.reb"))).contains("there is no");
    }

    @Test
    @DisplayName("a word's kind, what it takes and its help are told, and one that is not there says so")
    void describesAWord() {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(llm.use("word", given("name", "append")))
                .contains("APPEND series value", "ARGUMENTS", "REFINEMENTS", "/part").doesNotContain("\u001b");
        assertThat(llm.use("word", given("name", "no-such-word"))).contains("no-such-word")
                .doesNotContain("Rebol 3.22.5", "elsewhere");
        assertThat(llm.use("word", given("name", "sqlite"))).contains(
                "sqlite is an extension of JEBOL", "import 'sqlite", "jebol://manual/extensions/sqlite");
        assertThat(llm.failureOf("word", given("name", "quit append"))).contains("one word");
        assertThat(llm.failureOf("word", given("name", "12"))).contains("one word");
    }

    @Test
    @DisplayName("a function of the language says how it compares with Rebol's, and one that code put in its place does not")
    void comparesAWordWithRebols() {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(llm.use("word", given("name", "append"))).contains("Rebol 3.22.5 has it too", "takes the same")
                .doesNotContain("== language");
        assertThat(llm.use("word", given("name", "<>"))).contains("Rebol 3.22.5 has it too");
        assertThat(llm.use("word", given("name", "random"))).contains("on purpose", "secure randomness");
        assertThat(llm.use("word", given("name", "size-class?"))).contains("Rebol 3.22.5 does not have it");

        llm.use("evaluate", given("code", "append: func [{Adds one} number] [number + 1]"));
        assertThat(llm.use("word", given("name", "append"))).contains("APPEND number")
                .doesNotContain("Rebol 3.22.5");
    }

    @Test
    @DisplayName("a folder that is no app is refused with why, and the server goes on")
    void refusesWhatIsNoApp() throws Exception {
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);

        assertThat(llm.failureOf("run_app", given("folder", scratch.toString()))).contains("app.reb");
        assertThat(llm.use("run_app", UNTIL_READY.with("folder", app.folder().toString())))
                .contains("Run 1 is going on");
    }
}
