package dev.jebol.devtools.llm;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeDriver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.devtools.llm.AnLlmsProgram.NEWEST_WITH_HANDSHAKE;

@Timeout(300)
@ExtendWith(TheSuitesPageBrowsers.class)
class AnLlmWorksOnAnAppOnAPageEndToEndTest {

    private static final Pattern ADDRESS = Pattern.compile("http://127\\.0\\.0\\.1:\\d+/\\S*");
    private static final Message AT_LENGTH = Message.empty().with("wait", 60);
    private static final Message ON_A_PAGE = Message.empty().with("place", "page");
    private static final String COUNTING = """
            Rebol [title: "Notes"]
            count: 0
            add-to-count: func [amount [integer!]] [
                count: count + amount
                print ["count is" count]
            ]
            add-to-count 5
            add-to-count 7
            wait none
            """;
    private static final String WAITING = "is going on, waiting for something to happen.";

    @TempDir
    Path scratch;

    private final PageBrowsers browsers;
    private AnAppAnLlmWorksOn app;
    private AnLlmsProgram llm;

    AnLlmWorksOnAnAppOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void connect() throws Exception {
        app = AnAppAnLlmWorksOn.madeIn(scratch, "--web", COUNTING);
        llm = app.llm();
        llm.shakeHands(NEWEST_WITH_HANDSHAKE);
    }

    @AfterEach
    void disconnect() throws IOException {
        app.close();
    }

    private AnOperatorAtThePage openPageNamedIn(String answer) {
        return openPageNamedIn(answer, "chrome");
    }

    private AnOperatorAtThePage openPageNamedIn(String answer, String browser) {
        Matcher address = ADDRESS.matcher(answer);
        assertThat(address.find()).as(answer).isTrue();
        return new AnOperatorAtThePage(browsers, browser, address.group()).opensThePage();
    }

    @Test
    @DisplayName("the app's address is told, and once it is open a save changes the page, which is told about as it is now")
    void seesWhatASaveDidToThePage() throws Exception {
        String started = llm.use("run_app", ON_A_PAGE);
        assertThat(started).contains("is not open in a browser", "Open http://127.0.0.1:");

        try (AnOperatorAtThePage operator = openPageNamedIn(started)) {
            assertThat(llm.use("check_app", AT_LENGTH)).contains("Run 1 " + WAITING, "count is 5\ncount is 12");

            app.save("main.reb", COUNTING.replace("add-to-count 7", "add-to-count 8"));
            assertThat(llm.use("check_app", AT_LENGTH))
                    .contains("Run 2 " + WAITING, "count is 13").doesNotContain("count is 12");
            operator.waitUntilOutputContains("count is 13");

            app.save("main.reb", COUNTING + "]");
            assertThat(llm.use("check_app"))
                    .contains("main.reb does not load:", "waiting for something to happen, with the files from before.");

            app.save("main.reb", COUNTING.replace("add-to-count 5", "1 / 0"));
            assertThat(llm.use("check_app", AT_LENGTH)).contains("Run 3 is stopped at main.reb line 7 by an error", "zero");
        }
        assertThat(llm.use("check_app", AT_LENGTH.with("wait", 1))).contains("is not open in a browser", "Open http://127.0.0.1:");
    }

    @Test
    @DisplayName("an LLM sees the windows on the page, clicks and types in them, does so again after a save, and runs the app's tests there")
    void usesTheWindowsOnThePage() throws Exception {
        app.save("main.reb", AnLlmAtTheWindows.NOTES);

        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            assertThat(llm.use("check_app", AT_LENGTH)).contains("Run 1 " + WAITING);
            new AnLlmAtTheWindows(app).seesUsesAndTestsThem();
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    @Test
    @DisplayName("the command line's tests run on the page of an app whose own loop waits for a time")
    void testsAnAppThatLoopsOnATimedWait() throws Exception {
        app.save("main.reb", """
                Rebol [title: "Turns"]
                turns: 0
                view/no-wait/options [title "Turns" text "Turning"] [title: "Turns"]
                forever [wait 0:00:01 turns: turns + 1]
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it turns" [expect [turns > 0]]
                """);

        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            assertThat(app.ask("test", "--web", "--within", "20")).contains("1 passed, 0 failed");
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    @Test
    @DisplayName("the command line's tests run on the page of an app whose last line is one long wait")
    void testsAnAppInOneLongWait() throws Exception {
        app.save("main.reb", """
                Rebol [title: "Waits"]
                view/no-wait [count: text "0" button "Go" do [set-face count "gone"]]
                wait 0:05:00
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it goes" [click "Go" expect [sees "gone"]]
                """);

        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            assertThat(app.ask("test", "--web", "--within", "8")).contains("1 passed, 0 failed");
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    private static final String KEEPS_ITS_WORKER = """
            window.Worker = class extends window.Worker {
              constructor(...given) { super(...given); window.worker = this; }
            };
            """;
    private static final String FAILS_ITS_WORKER = """
            const round = {};
            round.round = round;
            window.worker.postMessage(round);
            """;

    private void savesTestsOfWhichTheSecondWaits() throws IOException {
        app.save("main.reb", """
                Rebol [title: "Waits"]
                view/no-wait/options [count: text "0" button "Go" do [set-face count "gone"]] [title: "Waits"]
                retitle: does [system/view/screen-gob/1/text: "Second" show system/view/screen-gob/1]
                do-events
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it goes" [click "Go" expect [sees "gone"]]
                test "it stays" [expect [retitle true] expect/within [false] 60]
                test "it comes last" [expect [true]]
                """);
    }

    private String tellOfTestsWhen(AnOperatorAtThePage operator, Runnable pageDies) throws Exception {
        Process testing = app.start("test", "--web", "--within", "30");
        try {
            operator.waitUntilTheTitleIs("Second");
            pageDies.run();
            assertThat(testing.waitFor(20, TimeUnit.SECONDS)).as("the tests ended soon after the page died").isTrue();
            return new String(testing.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            testing.destroyForcibly();
        }
    }

    @Test
    @DisplayName("tests whose page fails in the middle of one say why, which passed before it and which were not run")
    void saysThatThePageFailed() throws Exception {
        savesTestsOfWhichTheSecondWaits();
        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            ChromeDriver chrome = (ChromeDriver) operator.browser();
            chrome.executeCdpCommand("Page.enable", Map.of());
            chrome.executeCdpCommand("Page.addScriptToEvaluateOnNewDocument", Map.of("source", KEEPS_ITS_WORKER));

            String told = tellOfTestsWhen(operator, () -> chrome.executeScript(FAILS_ITS_WORKER));

            assertThat(told).contains("1 passed, 1 failed, 1 not run")
                    .contains("The app ended in the middle of it.", "The app's page failed: ", "circular structure")
                    .contains("it comes last");
        }
    }

    @Test
    @DisplayName("tests whose page crashes in the middle of one say so, which passed before it and which were not run")
    void saysThatThePageCrashed() throws Exception {
        savesTestsOfWhichTheSecondWaits();
        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            ChromeDriver chrome = (ChromeDriver) operator.browser();

            String told = tellOfTestsWhen(operator, () -> crash(chrome));

            assertThat(told).contains("1 passed, 1 failed, 1 not run")
                    .contains("The app's page went away without being closed.");
        }
    }

    private static void crash(ChromeDriver chrome) {
        try {
            chrome.executeCdpCommand("Page.crash", Map.of());
        } catch (WebDriverException crashed) {
            assertThat(crashed).hasMessageContaining("crash");
        }
    }

    @Test
    @DisplayName("an LLM tests an app whose own loop waits for a time, and a breakpoint in the loop stops it")
    void debugsAnAppThatLoopsOnATimedWait() throws Exception {
        app.save("main.reb", """
                Rebol [title: "Turns"]
                times: 0
                window: view/no-wait [count: text "0" button "Go" do [set-face count "gone"]]
                forever [
                    wait 0:00:01
                    times: times + 1
                ]
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it goes" [click "Go" expect [sees "gone"]]
                """);

        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            assertThat(llm.use("check_app", AT_LENGTH)).contains(WAITING);
            assertThat(llm.use("test_app")).contains("1 passed, 0 failed");
            assertThat(llm.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 6)))
                    .contains("It stands at main.reb line 6");
            assertThat(llm.use("check_app", AT_LENGTH.with("until", "nothing prints this").with("wait", 5)))
                    .contains("is stopped at main.reb line 6 by a breakpoint");
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    @Test
    @DisplayName("once a second browser with the app is closed, its tests run in the one still open")
    void testsInTheBrowserStillOpen() throws Exception {
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it has counted" [expect [count = 12]]
                """);
        String started = llm.use("run_app", ON_A_PAGE);

        try (AnOperatorAtThePage first = openPageNamedIn(started)) {
            first.waitUntilOutputContains("count is 12");
            try (AnOperatorAtThePage second = openPageNamedIn(started, "firefox")) {
                second.waitUntilOutputContains("count is 12");
            }
            assertThat(app.ask("test", "--web", "--within", "20")).contains("1 passed, 0 failed");
            assertThat(first.readErrorOutput()).isEmpty();
        }
    }

    @Test
    @DisplayName("a test on the page loads a file that is kept with the tests")
    void loadsWhatTheTestsShare() throws Exception {
        Files.createDirectories(app.folder().resolve("tests/helpers"));
        app.save("tests/helpers/help.reb", """
                Rebol [title: "Help"]
                helped: "yes"
                """);
        app.save("tests/first.reb", """
                Rebol [title: "Tests"]
                test "it is helped" [do %tests/helpers/help.reb expect [helped = "yes"]]
                """);

        try (AnOperatorAtThePage operator = openPageNamedIn(llm.use("run_app", ON_A_PAGE))) {
            assertThat(app.ask("test", "--web", "--within", "20")).contains("1 passed, 0 failed");
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    @Test
    @DisplayName("the page is stopped at a line, looked into, changed and let go on, and code is run in it as it waits")
    void debugsThePage() throws Exception {
        llm.use("set_breakpoint", Message.empty().with("file", "main.reb").with("line", 4).with("condition", "amount = 7"));
        String started = llm.use("run_app", ON_A_PAGE);

        try (AnOperatorAtThePage operator = openPageNamedIn(started)) {
            assertThat(llm.use("check_app", AT_LENGTH)).contains("Run 1 is stopped at main.reb line 4 by a breakpoint",
                    "count is 5", "amount = 7", "count = 5");
            assertThat(llm.use("evaluate", Message.empty().with("code", "count: 100"))).contains("100");
            assertThat(llm.use("resume", AT_LENGTH.with("how", "on"))).contains(WAITING, "count is 107");
            operator.waitUntilOutputContains("count is 107");

            assertThat(llm.use("evaluate", Message.empty().with("code", "add-to-count 1").with("in", "app")))
                    .contains("count is 108");
            operator.waitUntilOutputContains("count is 108");
        }
    }
}
