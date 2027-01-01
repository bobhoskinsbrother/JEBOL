package dev.jebol.dev;

import dev.jebol.debug.Debugger;
import dev.jebol.debug.dap.AnEditor;
import dev.jebol.debug.dap.ConnectedEditors;
import dev.jebol.debug.dap.RunElsewhere;
import dev.jebol.debug.dap.RunFollower;
import dev.jebol.debug.dap.RunningCopy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAppInTheSimulatorIsDebuggedThroughItsServerEndToEndTest {

    private static final String DEBUGGED = "jebol-dev/debugged";
    private static final String STOPPED = """
            {"type":"event","event":"stopped","editor":1,"body":{"reason":"breakpoint","threadId":1}}""";

    @TempDir
    Path directory;

    private final HttpClient app = HttpClient.newHttpClient();
    private DevServer server;
    private DebugPort port;
    private Socket connection;
    private AnEditor editor;

    private record WatchedApp(RunElsewhere run) implements ConnectedEditors.RunningApp {

        @Override
        public void startAgain() {
        }

        @Override
        public void end() {
        }

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            return run.describeRun(follower, List.of());
        }
    }

    @BeforeEach
    void serve() throws IOException {
        Files.writeString(directory.resolve("app.reb"), "title: {Notes}");
        Files.writeString(directory.resolve("main.reb"), "Rebol []\nprint 1\n");
        FilesOnThisMachine files = new FilesOnThisMachine(url -> Optional.empty());
        Debugger breakpoints = new Debugger(files);
        RunElsewhere run = new RunElsewhere(breakpoints);
        server = DevServer.serveSimulator(directory,
                Optional.of(new EditorsPages(run, List.of(directory.toString()))), 0);
        port = DebugPort.open(0, new ConnectedEditors(breakpoints, files, run, new WatchedApp(run), said -> { }),
                said -> { });
        connection = new Socket(InetAddress.getLoopbackAddress(), portIn(port.address()));
        editor = new AnEditor(connection.getInputStream(), connection.getOutputStream());
        editor.initialize();
        editor.attach();
        assertThat(editor.setBreakpoints(directory.resolve("main.reb").toString(), 2)).isEqualTo("2");
        editor.ask("configurationDone");
    }

    private static int portIn(String address) {
        return Integer.parseInt(address.substring(address.lastIndexOf(':') + 1));
    }

    @AfterEach
    void stop() throws IOException {
        connection.close();
        port.close();
        server.close();
    }

    private HttpRequest ask(String path) {
        return HttpRequest.newBuilder(URI.create(server.address() + path)).build();
    }

    private String askForPage() throws Exception {
        List<String> described = app.send(ask(DEBUGGED), HttpResponse.BodyHandlers.ofString()).body().lines().toList();
        assertThat(described.subList(1, described.size())).containsExactly(directory.toString());
        return described.get(0);
    }

    private BufferedReader connect(String page) throws Exception {
        HttpResponse<InputStream> events = app.send(ask("jebol-dev/editor?page=" + page),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(events.statusCode()).isEqualTo(200);
        return new BufferedReader(new InputStreamReader(events.body(), StandardCharsets.UTF_8));
    }

    private static String readUntil(BufferedReader events, String wanted) throws IOException {
        StringBuilder heard = new StringBuilder();
        for (String line = events.readLine(); !line.equals(wanted); line = events.readLine()) {
            heard.append(line).append('\n');
        }
        return heard.toString();
    }

    private void say(String page, String message) throws Exception {
        assertThat(app.send(HttpRequest.newBuilder(URI.create(server.address() + "jebol-dev/editor?page=" + page))
                .POST(HttpRequest.BodyPublishers.ofString(message)).build(), HttpResponse.BodyHandlers.discarding())
                .statusCode()).isEqualTo(204);
    }

    @Test
    @DisplayName("the app asks for a name and its folder's, is told what the editor set up, and the editor hears that it stopped")
    void tellsTheApp() throws Exception {
        String page = askForPage();

        try (BufferedReader events = connect(page)) {
            assertThat(readUntil(events, "event: begin")).contains("setBreakpoints", "main.reb", "configurationDone",
                    """
                    "editor":1""");
            say(page, STOPPED);
            assertThat(editor.awaitStopReason()).isEqualTo("breakpoint");
        }
    }

    @Test
    @DisplayName("an app that quits while it is held leaves the editor connected and going on, and its stream ends")
    void outlivesTheApp() throws Exception {
        String page = askForPage();

        try (BufferedReader events = connect(page)) {
            readUntil(events, "event: begin");
            say(page, STOPPED);
            editor.awaitStopReason();

            server.closeDebuggedPages();

            editor.awaitWentOn();
            assertThat(events.lines().toList()).last().isEqualTo("");
        }
        assertThat(askForPage()).isNotEqualTo(page);
    }

    @Test
    @DisplayName("an app somebody closes says no goodbye, and is found to be closed rather than said to have crashed")
    void isClosed() throws Exception {
        editor.checkFiles();

        try (BufferedReader events = connect(askForPage())) {
            readUntil(events, "event: begin");
            assertThat(editor.awaitRunBegan()).isEqualTo(1);
        }

        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
    }

    @Test
    @DisplayName("an app nobody asked to debug is told that it is not")
    void isNotDebugged() throws Exception {
        try (DevServer plain = DevServer.serveSimulator(directory, 0)) {
            assertThat(app.send(HttpRequest.newBuilder(URI.create(plain.address() + DEBUGGED)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(404);
        }
    }
}
