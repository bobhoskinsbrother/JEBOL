package dev.jebol.devtools;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.io.BufferedReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;

@ExtendWith(TheSuitesPageBrowsers.class)
@Timeout(180)
class ANewAppRunsAsItIsWrittenEndToEndTest {

    private static final String COUNT_BLUE_PIXELS = """
            const canvas = document.getElementById('screen');
            if (!canvas || !canvas.width || !canvas.height) return 0;
            const shown = canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data;
            let blue = 0;
            for (let at = 0; at < shown.length; at += 4) {
                if (shown[at + 2] - shown[at] > 60) blue++;
            }
            return blue;
            """;
    private static final Pattern ADDRESS = Pattern.compile("http://127\\.0\\.0\\.1:\\d+/\\S*");
    private static final int LEAST_OF_A_BUTTON = 500;
    private static final String MADE = "made ";
    private static final String MADE_THE_SITE = "made the site in ";

    private final PageBrowsers browsers;
    private TheDevtoolsJar devtools;
    private Path folder;
    private AnAppBeingWritten app;

    @TempDir
    Path scratch;

    ANewAppRunsAsItIsWrittenEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void writeApp() throws Exception {
        devtools = TheDevtoolsJar.aloneIn(scratch.resolve("downloads"));
        assertThat(devtools.run(scratch, "new", "my-notes", "--desktop", "--web")).contains("Wrote My Notes in");
        folder = scratch.resolve("my-notes");
        app = AnAppBeingWritten.withTheJar(scratch, folder, devtools);
    }

    @AfterEach
    void stop() {
        app.close();
    }

    @Test
    @DisplayName("with the jar alone, a new app shows its window in the browser and starts again on a save")
    void showsItsWindow() throws Exception {
        app.run("--web");

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome",
                app.waitForLine(line -> line.startsWith("http://127.0.0.1:"))).opensThePage()) {
            operator.waitUntilOutputContains("The app has started");
            new WebDriverWait(operator.browser(), Duration.ofSeconds(60)).until(browser ->
                    ((Number) ((JavascriptExecutor) browser).executeScript(COUNT_BLUE_PIXELS)).intValue()
                            >= LEAST_OF_A_BUTTON);
            assertThat(operator.browser().getTitle()).isEqualTo("My Notes");
            assertThat(operator.readErrorOutput()).isEmpty();

            app.save("main.reb", """
                    Rebol [title: "My Notes"]
                    print "changed"
                    """);
            operator.waitUntilOutputContains("changed");
        }
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows ends a stopped program without asking it, so it cannot stop the app it started; Ctrl-C reaches both there")
    @DisplayName("with the jar alone, an app runs here with a screen, and stopping the command ends it")
    void runsHere() throws Exception {
        app.save("main.reb", """
                Rebol [title: "My Notes"]
                print ["measured" pair? size-text make gob! [text: "Notes"]]
                """);

        app.run(Map.of("SSH_CONNECTION", ""));

        app.waitForLine("measured true");
        app.stopAndSeeThatNothingIsLeft();
        assertThat(app.readTheRest()).noneMatch(line -> line.contains("status"));
    }

    @Test
    @DisplayName("the tools jar runs an app from SSH on the chosen page port and tells the owner how to forward it")
    void runsOnAnSshPage() throws Exception {
        app.save("main.reb", """
                Rebol []
                view/options [label "First run"] [title: "Notes before a save"]
                """);
        int port;
        try (ServerSocket freeOnLoopback = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            port = freeOnLoopback.getLocalPort();
        }

        app.run(Map.of("SSH_CONNECTION", "192.0.2.10 61234 192.0.2.20 2202"),
                "--page-port", Integer.toString(port));

        String reloadAddress = app.waitForLine(line -> line.startsWith("http://127.0.0.1:"));
        Matcher page = ADDRESS.matcher(app.waitForLine(line -> line.startsWith("Screen: a page at ")));
        assertThat(page.find()).isTrue();
        assertThat(URI.create(page.group()).getPort()).isEqualTo(port);
        assertThat(URI.create(reloadAddress).getPort()).isNotEqualTo(port);
        assertThat(app.waitForLine(line -> line.startsWith("ssh ")))
                .contains("-L " + port + ":127.0.0.1:" + port + " -p 2202").endsWith("@192.0.2.20");
        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", page.group()).opensThePage()) {
            operator.waitUntilTheTitleIs("Notes before a save");
            app.save("main.reb", """
                    Rebol []
                    view/options [label "Second run"] [title: "Notes after a save"]
                    """);
            operator.waitUntilTheTitleIs("Notes after a save");
        }
    }

    @Test
    @DisplayName("with the jar alone, the tests a new app comes with pass on its page, and test fails when one of them does")
    void passesItsTests() throws Exception {
        assertThat(testOnPage()).satisfies(tested -> {
            assertThat(tested.said()).contains("1 passed, 0 failed");
            assertThat(tested.status()).isZero();
        });

        app.save("main.reb", Files.readString(folder.resolve("main.reb")).replace("Hello, ", "Goodbye, "));

        assertThat(testOnPage()).satisfies(tested -> {
            assertThat(tested.said()).contains("0 passed, 1 failed", "FAILED tests/first.reb", "line 6: expect",
                    "Goodbye, Ada");
            assertThat(tested.status()).isEqualTo(1);
        });
    }

    private record Tested(String said, int status) {
    }

    private Tested testOnPage() throws Exception {
        Process testing = new ProcessBuilder(devtools.commandFor("test", "--web")).directory(folder.toFile())
                .redirectErrorStream(true).start();
        try (BufferedReader told = testing.inputReader(StandardCharsets.UTF_8)) {
            StringBuilder said = new StringBuilder();
            String line = told.readLine();
            while (line != null && !ADDRESS.matcher(line).find()) {
                said.append(line).append("\n");
                line = told.readLine();
            }
            assertThat(line).as("the address, after %s", said).isNotNull();
            Matcher address = ADDRESS.matcher(line);
            assertThat(address.find()).isTrue();
            try (AnOperatorAtThePage operator =
                         new AnOperatorAtThePage(browsers, "chrome", address.group()).opensThePage()) {
                told.lines().forEach(rest -> said.append(rest).append("\n"));
                assertThat(operator.readErrorOutput()).isEmpty();
            }
            return new Tested(said.toString(), testing.waitFor());
        }
    }

    @Test
    @DisplayName("with the jar alone, package makes the site and this machine's desktop package, and says what it left out")
    void packagesWhatThisMachineCan() throws Exception {
        String said = devtools.run(folder, "package");

        assertThat(folder.resolve("build/jebol/web/site/index.html")).isRegularFile();
        Path packages = folder.resolve("build/jebol").resolve(Platform.runningHere().folder()).resolve("package");
        try (var made = Files.list(packages)) {
            assertThat(made).isNotEmpty().allSatisfy(each -> assertThat(filesNamedAsMade(said))
                    .anySatisfy(named -> assertThat(Files.isSameFile(named, each)).isTrue()));
        }
        for (Platform other : new Platform[]{Platform.LINUX, Platform.MACOS, Platform.WINDOWS}) {
            if (other != Platform.runningHere()) {
                assertThat(said).contains("left out: a package for " + other.named() + " is made only on");
            }
        }
    }

    private static List<Path> filesNamedAsMade(String said) {
        return said.lines()
                .filter(line -> line.startsWith(MADE) && !line.startsWith(MADE_THE_SITE))
                .map(line -> Path.of(line.substring(MADE.length()).strip()))
                .toList();
    }
}
