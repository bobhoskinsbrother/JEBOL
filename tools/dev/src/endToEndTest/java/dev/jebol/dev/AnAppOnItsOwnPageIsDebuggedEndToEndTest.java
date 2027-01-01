package dev.jebol.dev;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import dev.jebol.debug.dap.AnEditor;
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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@ExtendWith(TheSuitesPageBrowsers.class)
class AnAppOnItsOwnPageIsDebuggedEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path WEB_BUILD = Path.of(System.getProperty("jebol.webBuild", "build/generated/teavm/wasm-gc"));

    @TempDir
    Path directory;

    private final PageBrowsers browsers;
    private final List<Socket> connections = new ArrayList<>();
    private Path app;
    private Process session;
    private String address;
    private int port;

    AnAppOnItsOwnPageIsDebuggedEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void makeSite() throws IOException {
        app = Files.createDirectories(directory.resolve("app"));
        Path site = Files.createDirectories(directory.resolve("site"));
        try (Stream<Path> built = Files.list(WEB_BUILD)) {
            for (Path file : built.filter(Files::isRegularFile).toList()) {
                Files.copy(file, site.resolve(file.getFileName()));
            }
        }
        Files.copy(Path.of(System.getProperty("jebol.webPage")), site.resolve("index.html"));
        Files.writeString(site.resolve("app.json"), """
                {"files":["main.reb"],"look":"material","requires":[],"entry":"main.reb"}""");
    }

    @AfterEach
    void stop() throws IOException, InterruptedException {
        for (Socket connection : connections) {
            connection.close();
        }
        session.destroyForcibly().waitFor();
    }

    private String save(String name, String contents) throws IOException {
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        return Files.move(beside, app.resolve(name),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE).toString();
    }

    private void startServing(String... javaOptions) throws IOException {
        session = new ProcessBuilder(Stream.concat(Stream.concat(Stream.of(JAVA), Stream.of(javaOptions)), Stream.of("-jar", System.getProperty("jebol.devJar"), "--debug-port", "0",
                "--site", directory.resolve("site").toString(), app.toString())).toList())
                .directory(directory.toFile()).redirectErrorStream(true).start();
        BufferedReader said = session.inputReader(StandardCharsets.UTF_8);
        assertThat(said.readLine()).startsWith("Serving ");
        address = said.readLine();
        String debugging = said.readLine();
        assertThat(debugging).matches("Debugging at 127\\.0\\.0\\.1:\\d+\\.");
        port = Integer.parseInt(debugging.substring(debugging.lastIndexOf(':') + 1, debugging.length() - 1));
        Thread.ofVirtual().start(() -> said.lines().forEach(System.out::println));
    }

    private AnEditor attach() throws IOException {
        Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port);
        connections.add(connection);
        AnEditor editor = new AnEditor(connection.getInputStream(), connection.getOutputStream());
        editor.initialize();
        editor.attach();
        return editor;
    }

    private AnOperatorAtThePage openPage() {
        return new AnOperatorAtThePage(browsers, "chrome", address).opensThePage();
    }

    @Test
    @DisplayName("the page is answered only once the dev tools' service knows of the run, so a test started with the page finds it")
    void answersOnceItIsRegistered() throws Exception {
        save("main.reb", "Rebol [] print {hi}");
        Path service = AServiceThatTriesThePage.packInto(directory.resolve("service.jar"));

        startServing("-Djebol.devtools.announce=" + service);

        assertThat(directory.resolve(AServiceThatTriesThePage.OUTCOME)).hasContent("held back");
        try (HttpClient browser = HttpClient.newHttpClient()) {
            assertThat(browser.send(HttpRequest.newBuilder(URI.create(address)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("an app on its page is stopped at a breakpoint, looked into, changed and let go on, and a save keeps the breakpoint")
    void stopsAndGoesOn() throws Exception {
        String main = save("main.reb", """
                Rebol []
                add-up: func [a b /local sum] [
                    sum: a + b
                    sum
                ]
                print [{the sum is} add-up 1 2]
                """);
        startServing();
        AnEditor editor = attach();
        assertThat(editor.setBreakpoints(main, 4)).isEqualTo("4");
        editor.ask("configurationDone");

        try (AnOperatorAtThePage operator = openPage()) {
            assertThat(editor.awaitStop()).isEqualTo("breakpoint add-up:4 main.reb:6");
            assertThat(editor.findPathOfNewestCall()).isEqualTo(main);
            assertThat(editor.evaluate("sum")).isEqualTo("3");
            editor.evaluate("sum: 40 + 2");
            editor.ask("continue");
            operator.waitUntilOutputContains("the sum is 42");

            save("main.reb", """
                    Rebol []

                    add-up: func [a b /local sum] [
                        ; one line further down
                        sum: a * b
                        sum
                    ]
                    print [{the product is} add-up 6 7]
                    """);

            assertThat(editor.awaitMoved()).isEqualTo("first to 5");
            assertThat(editor.awaitStop()).isEqualTo("breakpoint add-up:5 main.reb:8");
            editor.ask("next");
            assertThat(editor.awaitStop()).isEqualTo("step add-up:6 main.reb:8");
            assertThat(editor.evaluate("sum")).isEqualTo("42");
            editor.ask("continue");
            operator.waitUntilOutputContains("the product is 42");
        }
    }

    @Test
    @DisplayName("a loop that never waits is paused, a breakpoint is set in it while it runs, and an editor that leaves lets it run on")
    void pausesABusyLoop() throws Exception {
        String main = save("main.reb", """
                Rebol []
                n: 0
                done: false
                print {counting}
                until [
                    n: n + 1
                    done
                ]
                print {counted}
                """);
        startServing();
        try (AnOperatorAtThePage operator = openPage()) {
            operator.waitUntilOutputContains("counting");
            AnEditor editor = attach();
            editor.ask("configurationDone");

            editor.ask("pause");
            assertThat(editor.awaitStop()).startsWith("pause main.reb:");
            editor.ask("continue");
            editor.setBreakpoints(main, 7);
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:7");
            editor.evaluate("done: true");
            editor.leave(false);

            operator.waitUntilOutputContains("counted");
        }
    }

    @Test
    @DisplayName("restart starts the page's app again, a page that is closed lets go of the editor, and the next one opened is debugged")
    void startsAgain() throws Exception {
        String main = save("main.reb", "Rebol []\ncount: 1\nprint [{count} count]\n");
        startServing();
        AnEditor editor = attach();
        editor.setBreakpoints(main, 3);
        editor.ask("configurationDone");

        try (AnOperatorAtThePage operator = openPage()) {
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
            editor.evaluate("count: 2");
            editor.ask("restart");
            editor.awaitWentOn();
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
            assertThat(editor.evaluate("count")).isEqualTo("1");

            operator.leavesTheOrigin();
            editor.awaitWentOn();
            operator.returnsToThePage();
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
            editor.ask("continue");
            operator.waitUntilOutputContains("count 1");
        }
    }

    @Test
    @DisplayName("whoever has just saved a file is told which run has it, what that run printed on its page and how it ended")
    void saysWhichRunHasTheFiles() throws Exception {
        save("main.reb", "Rebol []\nprint {first}\n");
        startServing();
        AnEditor editor = attach();
        assertThat(editor.checkFiles()).isEqualTo("run 1, not open");
        editor.ask("configurationDone");

        try (AnOperatorAtThePage operator = openPage()) {
            assertThat(editor.awaitRunBegan()).isEqualTo(1);
            assertThat(editor.awaitRunEnded()).isEqualTo("The app has ended.");
            assertThat(editor.takePrinted()).isEqualTo("first\n");
            operator.waitUntilOutputContains("first");

            save("main.reb", "Rebol []\nprint {second}\nwait none\n");
            assertThat(editor.checkFiles()).isEqualTo("run 2");
            assertThat(editor.awaitRunBegan()).isEqualTo(2);
            editor.awaitRunWaits();
            assertThat(editor.takePrinted()).isEqualTo("second\n");

            save("main.reb", "Rebol []\nprint [\n");
            assertThat(editor.checkFiles()).startsWith("run 2\nmain.reb does not load:\n");

            save("main.reb", "Rebol []\nprint {third}\n1 / 0\n");
            assertThat(editor.checkFiles()).isEqualTo("run 3");
            assertThat(editor.awaitRunBegan()).isEqualTo(3);
            assertThat(editor.awaitRunEnded()).isEqualTo("The app stopped at an error.");
            assertThat(editor.takePrinted()).startsWith("third\n** math error:");
        }
    }

    @Test
    @DisplayName("a page that is held goes on when the command that served it is stopped")
    void goesOnWithoutTheCommand() throws Exception {
        String main = save("main.reb", "Rebol []\ncount: 1\nprint [{count} count]\n");
        startServing();
        AnEditor editor = attach();
        editor.setBreakpoints(main, 3);
        editor.ask("configurationDone");

        try (AnOperatorAtThePage operator = openPage()) {
            editor.awaitStop();
            assertThat(operator.readOutput()).doesNotContain("count 1");

            session.destroy();

            operator.waitUntilOutputContains("count 1");
        }
    }

    @Test
    @DisplayName("an app that waits in its window for a click is stopped by it, and takes the next click when it has gone on")
    void stopsAtAClick() throws Exception {
        String main = save("main.reb", """
                Rebol []
                clicks: 0
                count: func [event] [
                    if event/type = 'down [
                        clicks: clicks + 1
                        print [{clicked} clicks]
                    ]
                    event
                ]
                handle-events [name: 'counting priority: 100 handler: :count]
                view/no-wait make gob! compose [size: (system/view/screen-gob/size) color: 200.200.200]
                print {ready}
                do-events
                """);
        startServing();
        AnEditor editor = attach();
        editor.setBreakpoints(main, 6);
        editor.ask("configurationDone");
        try (AnOperatorAtThePage operator = openPage()) {
            operator.waitUntilOutputContains("ready");

            operator.clicksTheScreen();
            assertThat(editor.awaitStop()).startsWith("breakpoint ");
            editor.evaluate("clicks: 10");
            editor.ask("continue");
            operator.waitUntilOutputContains("clicked 10");

            operator.clicksTheScreen();
            editor.awaitStop();
            assertThat(editor.evaluate("clicks")).isEqualTo("11");
            editor.ask("continue");
            operator.waitUntilOutputContains("clicked 11");
        }
    }
}
