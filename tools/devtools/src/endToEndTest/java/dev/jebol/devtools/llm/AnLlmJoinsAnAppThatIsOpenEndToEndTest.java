package dev.jebol.devtools.llm;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import dev.jebol.debug.dap.AnEditor;
import dev.jebol.debug.dap.Message;
import dev.jebol.devtools.TheDevtoolsJar;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;

@ExtendWith(TheSuitesPageBrowsers.class)
@Timeout(300)
class AnLlmJoinsAnAppThatIsOpenEndToEndTest {

    private static final String SCREEN = "Screen: a page at ";
    private static final Message AT_LENGTH = Message.empty().with("wait", 60);
    private static final Message UNTIL_READY = AT_LENGTH.with("until", "ready");
    private static final String COUNTING = """
            Rebol [title: "Notes"]
            count: 0
            print "ready"
            while [line: input] [
                count: count + 1
                print [line count]
            ]
            """;

    @TempDir
    Path scratch;

    private AnAppAnLlmWorksOn app;
    private AnLlmsProgram llm;
    private Process opened;
    private BufferedReader said;

    @BeforeEach
    void connect() throws Exception {
        app = AnAppAnLlmWorksOn.madeIn(scratch, "--desktop", COUNTING);
        llm = app.llm();
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
    }

    @AfterEach
    void disconnect() throws IOException {
        try {
            if (opened != null) {
                new StartedProcess(opened).close();
            }
        } finally {
            app.close();
        }
    }

    private void open(String... more) throws IOException {
        String[] words = Stream.concat(Stream.of("run", "--screen=window", "--debug-port", "0"),
                Stream.of(more)).toArray(String[]::new);
        opened = app.start(words);
        said = opened.inputReader(StandardCharsets.UTF_8);
        awaitSaid("ready");
    }

    private void awaitSaid(String wanted) throws IOException {
        StringBuilder heard = new StringBuilder();
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            if (line.equals(wanted)) {
                return;
            }
            heard.append(line).append('\n');
        }
        throw new AssertionError("the app never said " + wanted + " but " + heard);
    }

    private void type(String line) throws IOException {
        opened.getOutputStream().write((line + "\n").getBytes(StandardCharsets.UTF_8));
        opened.getOutputStream().flush();
    }

    @Test
    @DisplayName("run_app takes the app a person has open, which goes on when the LLM is done with it")
    void joinsTheOpenApp() throws Exception {
        open();
        int port = debugPort();

        assertThat(llm.use("run_app", Message.empty()))
                .contains("The app was open already, on this computer", "Run 1 is going on");
        type("one");
        awaitSaid("one 1");
        assertThat(llm.use("check_app", AT_LENGTH.with("until", "one 1"))).contains("one 1");
        llm.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 5));
        type("two");
        assertThat(llm.use("check_app", AT_LENGTH.with("until", "never"))).contains("is stopped at main.reb line 5");
        assertThat(llm.use("evaluate", Message.empty().with("code", "count: 40"))).contains("40");
        llm.use("clear_breakpoints");
        llm.use("resume", Message.empty().with("how", "on").with("wait", 0));
        awaitSaid("two 41");

        app.save("main.reb", COUNTING.replace("count: 0", "count: 10"));
        assertThat(llm.use("check_app", UNTIL_READY)).contains("Run 2 is going on");
        awaitSaid("ready");
        assertThat(llm.use("stop_app")).contains("The app goes on");
        type("three");
        awaitSaid("three 11");

        assertThat(debugPort()).isEqualTo(port);
        assertThat(llm.use("run_app", Message.empty())).contains("The app was open already", "Run 2 is going on");
    }

    @Test
    @DisplayName("an app open in one place is not opened in another beside it")
    void refusesASecondPlace() throws Exception {
        open();

        assertThat(llm.failureOf("run_app", AT_LENGTH.with("place", "page")))
                .contains("the app is open already, on this computer");
    }

    @Test
    @DisplayName("an app the LLM started can be joined, and its port is forgotten once it is stopped")
    void canBeJoined() throws Exception {
        app.save("main.reb", COUNTING.replace("while [line: input]", "forever [wait 1]  while [line: input]"));
        assertThat(llm.use("run_app", UNTIL_READY)).contains("Run 1 is going on").doesNotContain("open already");

        int port = debugPort();
        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port)) {
            AnEditor window = new AnEditor(connection.getInputStream(), connection.getOutputStream());
            window.initialize();
            window.attach();
            window.ask("configurationDone");
            llm.use("resume", Message.empty().with("how", "pause"));
            assertThat(window.awaitStop()).startsWith("pause main.reb:");
        }

        assertThat(llm.use("stop_app")).contains("The app is stopped.");
        assertThat(app.ask("get-debug-port", ".")).contains("Run this app before attaching a debugger");
    }

    @Test
    @DisplayName("a note left behind by an app that is no longer there is not believed")
    void passesOverAnOldNote() throws Exception {
        Path note = app.folder().resolve("build/jebol/run/open.json");
        Files.createDirectories(note.getParent());
        long ended = new ProcessBuilder(new TheDevtoolsJar(scratch.resolve("jar/jebol-devtools.jar"))
                .commandFor("--help")).redirectErrorStream(true).start().onExit().join().pid();
        Files.writeString(note, Message.empty().with("port", 1).with("process", (int) ended).with("place", "here")
                .write());
        app.save("main.reb", "Rebol [] print {ready} forever [wait 1]");

        assertThat(llm.use("run_app", UNTIL_READY)).contains("Run 1 is going on").doesNotContain("open already");
    }

    @Test
    @DisplayName("whoever has the app open is told what the LLM does in it, and what came of it")
    void saysWhatItDoes() throws Exception {
        app.save("main.reb", """
                Rebol [title: "Notes"]
                print "ready"
                wait none
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it adds" [expect [1 + 1 = 2]]
                """);
        open();
        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}),
                 debugPort())) {
            AnEditor window = new AnEditor(connection.getInputStream(), connection.getOutputStream());
            window.initialize();
            window.attach();
            window.checkFiles();

            llm.use("run_app", AT_LENGTH);
            llm.use("evaluate", Message.empty().with("code", "1 + 1").with("in", "app"));
            llm.failureOf("evaluate", Message.empty().with("code", "1 + {a}").with("in", "app"));
            llm.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 9));
            llm.use("test_app", AT_LENGTH);

            assertThat(List.of(window.awaitWork(), window.awaitWork(), window.awaitWork(), window.awaitWork(),
                    window.awaitWork(), window.awaitWork(), window.awaitWork()))
                    .containsExactly("LLM: works on this app",
                            "LLM: runs code: 1 + 1",
                            "LLM: runs code: 1 + {a}",
                            "LLM: failed: + does not allow #(string!) for its value2 argument",
                            "LLM: sets a breakpoint: main.reb line 9",
                            "LLM: runs the tests",
                            "LLM: 1 passed, 0 failed");
        }
    }

    @Test
    @DisplayName("what a person turns off for the app is refused at once, with nothing in the app starting again")
    void doesOnlyWhatIsAllowed() throws Exception {
        TheDevtoolsJar devtools = new TheDevtoolsJar(scratch.resolve("jar/jebol-devtools.jar"));
        open();
        assertThat(llm.use("run_app", Message.empty().with("wait", 0))).contains("Run 1 is going on");
        assertThat(llm.use("evaluate", Message.empty().with("code", "1 + 1"))).contains("2");

        assertThat(devtools.run(app.folder(), "ai", "--on", "--only", "run,debug")).contains("on for: run, debug");

        assertThat(llm.failureOf("evaluate", Message.empty().with("code", "1 + 1")))
                .contains("running code is turned off for this app");
        assertThat(llm.ask("tools/list", Message.empty()).parts("tools"))
                .extracting(each -> each.text("name").orElseThrow())
                .contains("run_app", "set_breakpoint").doesNotContain("evaluate", "word", "see_app", "test_app");
        assertThat(llm.use("check_app")).contains("Run 1 is going on");
        assertThat(devtools.run(app.folder(), "ai", "--off")).contains("AI is off");
        assertThat(llm.failureOf("check_app", Message.empty())).contains("AI is turned off for this app");
    }

    @Test
    @DisplayName("the command line's tests run in the app that is open, which goes on afterwards")
    void testsTheOpenApp() throws Exception {
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it counts from none" [expect [count = 0]]
                """);
        app.save("main.reb", """
                Rebol [title: "Notes"]
                count: 0
                print "ready"
                wait none
                """);
        open();

        Path results = scratch.resolve("results.json");
        assertThat(app.ask("test", "--results", results.toString())).contains("1 passed, 0 failed");

        assertThat(Message.read(Files.readString(results)).parts("tests")).singleElement()
                .satisfies(each -> assertThat(each.text("name")).contains("it counts from none"));
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "one that is slow" [expect/within [count = 1] 60]
                """);
        assertThat(app.ask("test", "--within", "3", "--results", results.toString()))
                .contains("0 passed, 0 failed, 1 not run", "The 3 seconds for the tests ran out in tests/first.reb");
        assertThat(Message.read(Files.readString(results)).text("timeRanOut").orElseThrow())
                .startsWith("The 3 seconds for the tests ran out");
        awaitSaid("ready");
        assertThat(debugPort()).isPositive();
        assertThat(opened.isAlive()).isTrue();
    }

    @Test
    @DisplayName("the tests of a file begin once the app has loaded, however long a file it loads")
    void testsAnAppOnceItsLongFileHasLoaded() throws Exception {
        app.save("part.reb", IntStream.rangeClosed(1, 900)
                .mapToObj(each -> "word-%d: function [n [integer!]] [either n > %1$d [n + %1$d] [n - 1]]".formatted(each))
                .collect(Collectors.joining("\n", "Rebol [title: {Part}]\n", "\n")));
        app.save("main.reb", """
                Rebol [title: "Loads"]
                do %part.reb
                loaded: "yes"
                forever [wait 0:00:01]
                """);
        for (String file : List.of("first", "second", "third")) {
            app.save("tests/" + file + ".reb", """
                    Rebol [title: "Tests"]
                    seen: loaded
                    test "it saw the word" [expect [seen = "yes"]]
                    """);
        }

        assertThat(app.ask("test", "--within", "30")).contains("3 passed, 0 failed");
    }

    @Test
    @DisplayName("the time given for the tests counts the time the app takes to start, one that never comes to rest included")
    void countsTheStartOfTheAppInTheTimeForTheTests() throws Exception {
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "one that is slow" [expect/within [count = 1] 60]
                """);
        app.save("main.reb", """
                Rebol [title: "Notes"]
                count: 0
                print "ready"
                wait 600
                """);
        open();
        Path results = scratch.resolve("results.json");

        assertThat(app.ask("test", "--within", "3", "--results", results.toString()))
                .contains("0 passed, 0 failed, 1 not run", "The 3 seconds for the tests ran out");

        assertThat(Message.read(Files.readString(results)).number("milliseconds").orElseThrow()).isLessThan(8_000);
    }

    @Test
    @DisplayName("an app whose window is on a page that no browser has says where to open it, and is tested and stopped once it is open")
    void saysWhereToOpenAPage(PageBrowsers browsers) throws Exception {
        app.save("main.reb", """
                Rebol [title: "Turns"]
                times: 0
                view/no-wait [count: text "0" button "Go" do [set-face count "gone"]]
                forever [
                    wait 0:00:01
                    times: times + 1
                ]
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it goes" [click "Go" expect [sees "gone"]]
                """);
        opened = app.start("run", "--screen=web", "--debug-port", "0");
        said = opened.inputReader(StandardCharsets.UTF_8);
        String page = awaitPage();
        String toOpen = "The app is not open in a browser. Open " + page + " in one";

        assertThat(llm.use("run_app", Message.empty())).contains(toOpen);
        assertThat(llm.use("check_app", Message.empty().with("wait", 1))).contains(toOpen);
        assertThat(llm.failureOf("test_app", Message.empty().with("wait", 1))).contains(toOpen);
        llm.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 6));

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", page).opensThePage()) {
            assertThat(llm.use("check_app", AT_LENGTH.with("until", "nothing prints this")))
                    .contains("Run 1 is stopped at main.reb line 6 by a breakpoint");
            llm.use("clear_breakpoints");
            llm.use("resume", Message.empty().with("how", "on").with("wait", 0));
            assertThat(llm.use("test_app")).contains("1 passed, 0 failed");
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    private String awaitPage() throws IOException {
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            if (line.startsWith(SCREEN)) {
                return line.substring(SCREEN.length(), line.indexOf(" -- "));
            }
        }
        throw new AssertionError("the app never said where its page is");
    }

    private int debugPort() throws IOException, InterruptedException {
        String port = app.ask("get-debug-port", ".");
        assertThat(port).as(app::describeService).matches("[0-9]+");
        return Integer.parseInt(port);
    }
}
