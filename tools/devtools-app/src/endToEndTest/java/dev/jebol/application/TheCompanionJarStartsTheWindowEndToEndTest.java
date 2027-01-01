package dev.jebol.application;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import dev.jebol.debug.dap.Message;
import dev.jebol.debug.dap.MessageStream;
import dev.jebol.devtools.AnAppBeingWritten;
import dev.jebol.devtools.TheDevtoolsJar;
import dev.jebol.devtools.llm.AnLlmsProgram;
import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.bidi.module.Script;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;

@Timeout(90)
class TheCompanionJarStartsTheWindowEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Pattern ADDRESS = Pattern.compile("http://[^ ]+");
    private static final String RECORD_SHOWN_TEXT = """
            () => {
                window.shownText = new Map();
                const clearRect = CanvasRenderingContext2D.prototype.clearRect;
                CanvasRenderingContext2D.prototype.clearRect = function (x, y, width, height) {
                    if (this.canvas.id === 'screen' && x === 0 && y === 0
                            && width === this.canvas.width && height === this.canvas.height) {
                        window.shownText.clear();
                    }
                    return clearRect.call(this, x, y, width, height);
                };
                const fillText = CanvasRenderingContext2D.prototype.fillText;
                CanvasRenderingContext2D.prototype.fillText = function (text, x, y, ...rest) {
                    if (this.canvas.id === 'screen') {
                        const point = this.getTransform().transformPoint(new DOMPoint(x, y));
                        window.shownText.set(text, [point.x, point.y - 5, this.fillStyle]);
                    }
                    return fillText.call(this, text, x, y, ...rest);
                };
            }""";

    @TempDir
    Path scratch;

    @AfterEach
    void endWhatStillRunsFromScratch() throws Exception {
        List<ProcessHandle> left = ProcessHandle.allProcesses()
                .filter(each -> each.info().commandLine().filter(line -> line.contains(scratch.toString())).isPresent())
                .toList();
        List<CompletableFuture<ProcessHandle>> ends = left.stream().map(ProcessHandle::onExit).toList();
        left.forEach(ProcessHandle::destroyForcibly);
        for (CompletableFuture<ProcessHandle> end : ends) {
            end.get(10, TimeUnit.SECONDS);
        }
    }

    private Path copyJar(String property, String name) throws IOException {
        return Files.copy(Path.of(System.getProperty(property)), scratch.resolve(name));
    }

    private ProcessBuilder startCompanion(String... arguments) throws IOException {
        Path temporary = Files.createDirectories(scratch.resolve("temporary"));
        List<String> command = new ArrayList<>(List.of(JAVA, "-Djava.awt.headless=true",
                "-Djava.io.tmpdir=" + temporary, "-jar", copyJar("jebol.devtoolsAppJar", "jebol-devtools-app.jar").toString()));
        command.addAll(List.of(arguments));
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.toFile()).redirectErrorStream(true);
        return withTestHome(starting);
    }

    private ProcessBuilder withTestHome(ProcessBuilder starting) throws IOException {
        return withTestHome(starting, scratch.resolve("home"));
    }

    private static ProcessBuilder withTestHome(ProcessBuilder starting, Path home) throws IOException {
        starting.environment().put("HOME", Files.createDirectories(home).toString());
        String data = Files.createDirectories(home.resolve("Library/Application Support")).toString();
        for (String name : List.of("XDG_DATA_HOME", "APPDATA")) {
            starting.environment().put(name, data);
        }
        return starting;
    }

    private Path testDataHome() {
        return scratch.resolve("home/Library/Application Support");
    }

    private static String readAddress(BufferedReader said) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            lines.add(line);
            Matcher address = ADDRESS.matcher(line);
            if (address.find()) {
                return address.group();
            }
        }
        throw new AssertionError("it ended without an address, having said " + lines);
    }

    private static ProcessHandle windowOf(Process companion) {
        return companion.children()
                .filter(child -> child.info().command().map(Path::of).map(Path::getFileName).map(Path::toString)
                        .filter(name -> name.startsWith("java")).isPresent())
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("the tools jar alone opens two workbenches on one service and prints how to reach each page over SSH")
    void opensFromTheToolsJar() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                print "ready for both workbenches"
                forever [wait 0.1]
                """);
        Process first = openWorkbench(tools, app, 0);
        Process second = null;
        try (HttpClient http = HttpClient.newHttpClient()) {
            URI firstPage = workbenchPage(first);
            assertThat(http.send(HttpRequest.newBuilder(firstPage).build(), HttpResponse.BodyHandlers.ofString())
                    .statusCode()).isEqualTo(200);
            Path file = connectionFile(first);
            String connection = Files.readString(file);
            try (InputStream firstPaint = watchPage(http, firstPage);
                 Client owner = new Client(http, connection, "owner")) {
                assertThat(firstPaint.read()).isEqualTo(':');
                String recent = owner.receive("[recent-apps ");
                if (!recent.contains("Notes")) {
                    recent = owner.receive("[recent-apps ");
                }
                assertThat(recent).contains("Notes");
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                assertThat(owner.ask(2, """
                        run-app until-output "ready for both workbenches" timeout 30"""))
                        .contains("succeeded", "ready for both workbenches");
                int port;
                try (ServerSocket freeOnLoopback = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
                    port = freeOnLoopback.getLocalPort();
                }
                second = openWorkbench(tools, app, port);
                URI secondPage = workbenchPage(second);
                assertThat(secondPage.getPort()).isEqualTo(port);
                assertThat(secondPage.getPort()).isNotEqualTo(firstPage.getPort());
                assertThat(http.send(HttpRequest.newBuilder(secondPage).build(), HttpResponse.BodyHandlers.ofString())
                        .statusCode()).isEqualTo(200);
                try (InputStream secondPaint = watchPage(http, secondPage)) {
                    assertThat(secondPaint.read()).isEqualTo(':');
                    assertThat(owner.receive("[recent-apps ")).contains("Notes");
                    HttpRequest closeFirst = HttpRequest.newBuilder(firstPage.resolve("event"))
                            .POST(HttpRequest.BodyPublishers.ofString("""
                                    {"type":"close"}""")).build();
                    assertThat(http.send(closeFirst, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
                    assertThat(first.waitFor(10, TimeUnit.SECONDS)).isTrue();
                    assertThat(first.exitValue()).isZero();
                    assertThat(Files.readString(file).equals(connection)).as("both pages use one service").isTrue();
                    assertThat(owner.ask(3, "get-app-status")).contains("succeeded app-state [running");
                    assertThat(owner.ask(4, "stop-service")).isEqualTo("[4 succeeded]");
                }
            }
        } finally {
            if (second != null) {
                stopWorkbench(second);
            }
            stopWorkbench(first);
        }
    }

    private Process openWorkbench(Path tools, Path app, int port) throws IOException {
        ProcessBuilder starting = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(),
                "open", "--screen=web", "--port", Integer.toString(port), app.toString()))
                .directory(scratch.toFile()).redirectErrorStream(true);
        starting.environment().put("SSH_CONNECTION", "192.0.2.10 61234 192.0.2.20 2202");
        return starting.start();
    }

    private static URI workbenchPage(Process opened) throws IOException {
        BufferedReader said = new BufferedReader(new InputStreamReader(opened.getInputStream(), StandardCharsets.UTF_8));
        URI page = URI.create(readAddress(said));
        assertThat(said.readLine()).contains("ssh", "-L " + page.getPort() + ":127.0.0.1:" + page.getPort());
        return page;
    }

    private static InputStream watchPage(HttpClient http, URI page) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(page.resolve("paint")).build(), HttpResponse.BodyHandlers.ofInputStream())
                .body();
    }

    private static void stopWorkbench(Process opened) throws InterruptedException {
        opened.descendants().forEach(ProcessHandle::destroy);
        opened.destroy();
        if (!opened.waitFor(5, TimeUnit.SECONDS)) {
            opened.destroyForcibly().waitFor();
        }
    }

    @Test
    @ExtendWith(TheSuitesPageBrowsers.class)
    @DisplayName("the browser workbench opens and debugs a remote app and remembers only the service's address")
    void connectsFromTheBrowser(PageBrowsers browsers) throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                print "read from the service machine"
                """);
        Files.createDirectory(app.resolve("remote-documents"));
        try (AnAppBeingWritten browser = AnAppBeingWritten.withTheJar(scratch, copyBrowserWorkbench(),
                new TheDevtoolsJar(tools))) {
            browser.run("--web");
            String page = browser.waitForLine(line -> line.startsWith("http://127.0.0.1:"));
            useServiceFromThePage(browsers, page, app);
        }
    }

    private void useServiceFromThePage(PageBrowsers browsers, String page, Path app) throws Exception {
        ProcessBuilder starting = startCompanion("--service").redirectOutput(scratch.resolve("service.log").toFile());
        URI site = URI.create(page);
        starting.environment().put("JEBOL_WORKBENCH_ORIGINS", site.getScheme() + "://" + site.getRawAuthority());
        Process service = starting.start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            String connection = Files.readString(connectionFile(service));
            String address = "ws://127.0.0.1:" + Client.field(connection, "port", "\\d+") + "/";
            String key = Client.field(connection, "owner", "[0-9A-Fa-f]{64}");
            try (Client owner = new Client(http, connection, "owner")) {
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", page).opensThePage()) {
                    Script scripts = new Script(operator.browser());
                    String recording = scripts.addPreloadScript(RECORD_SHOWN_TEXT);
                    try {
                        operator.browser().navigate().refresh();
                        waitForShownText(operator, "Service URL");
                        waitForShownText(operator, "Cannot reach the service.");
                        operator.types(address + key);
                        operator.pressesEnter();
                        waitForShownText(operator, "Choose an app.");
                        waitForShownText(operator, "Your apps");
                        clickOnShownText(operator, "Notes");
                        waitForShownText(operator, "read from the service machine");
                        assertThat(pressesF5(operator, false)).isFalse();
                        assertThat(((JavascriptExecutor) operator.browser()).executeScript("""
                                const keyword = window.shownText.get('Rebol');
                                const literal = [...window.shownText.entries()]
                                    .find(([text]) => text.includes('read from the service machine'));
                                return Boolean(keyword && literal && keyword[2] !== literal[1][2]);
                                """)).isEqualTo(true);
                        assertThat(owner.receive("[recent-apps ")).contains("Notes");
                        clickOnShownText(operator, "Start");
                        clickOnShownText(operator, "Open another folder");
                        waitForShownText(operator, "remote-documents/");
                        clickOnShownText(operator, "Cancel");
                        clickOnShownText(operator, "Build with AI");
                        clickOnShownText(operator, "Allow AI");
                        waitForShownText(operator, "Copy MCP settings");

                        Files.writeString(app.resolve("main.reb"), """
                                Rebol []
                                print "a change made on the service machine"
                                """);
                        clickOnShownText(operator, "View changes");
                        waitForShownText(operator, "+ print \"a change made on the service machine\"");

                        assertThat(owner.ask(2, "set-breakpoint %main.reb 2")).startsWith("[2 succeeded");
                        assertThat(owner.ask(3, "run-app")).startsWith("[3 succeeded");
                        waitForShownText(operator, "Paused at main.reb:2");
                        waitForShownText(operator, "●");
                        waitForShownText(operator, "Variables");
                        clickOnShownText(operator, "Breakpoint...");
                        waitForShownText(operator, "Breakpoint at main.reb:2");
                        clickOnShownText(operator, "Cancel");
                        waitForHiddenText(operator, "Breakpoint at main.reb:2");
                        assertThat(pressesF5(operator, true)).isFalse();
                        assertThat(pressesF5(operator, false)).isTrue();
                        String ended = owner.receive("[app-state ended");
                        waitForShownText(operator, Client.field(ended, "reason", "[^\"}\\r\\n]+"));
                        assertThat(pressesF5(operator, false)).isFalse();

                        operator.browser().navigate().refresh();
                        waitForShownText(operator, address);
                        clickOnShownText(operator, address);
                        operator.pressesEnter();
                        waitForShownText(operator, "Enter the owner key at the end of the service URL.");
                    } finally {
                        scripts.removePreloadScript(recording);
                    }
                }
                assertThat(owner.ask(4, "stop-service")).isEqualTo("[4 succeeded]");
                assertThat(service.waitFor(10, TimeUnit.SECONDS)).isTrue();
            }
        } finally {
            stopWorkbench(service);
        }
    }

    @Test
    @ExtendWith(TheSuitesPageBrowsers.class)
    @DisplayName("the browser opens on its serving host, recovers from interrupted folder choices and switches services")
    void connectsToTheServingHost(PageBrowsers browsers) throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Files.writeString(app.resolve("main.reb"), "Rebol [] print \"From the serving host\"");
        Path other = scratch.resolve("other notes");
        new TheDevtoolsJar(tools).run(scratch, "new", other.toString(), "--desktop", "--title", "Other service notes");
        Files.writeString(other.resolve("main.reb"), "Rebol [] print \"From the other service\"");

        Path workbench = copyBrowserWorkbench();
        new TheDevtoolsJar(tools).run(workbench, "package", "--web");
        try (WorkbenchSite site = new WorkbenchSite(workbench.resolve("build/jebol/web/site"))) {
            URI page = URI.create(site.origin() + "/");
            ProcessBuilder starting = startCompanion("--service")
                    .redirectOutput(scratch.resolve("service.log").toFile());
            starting.environment().put("JEBOL_WORKBENCH_ORIGINS", site.origin());
            Process service = starting.start();
            try (HttpClient http = HttpClient.newHttpClient()) {
                HttpResponse<String> workbenchPage = http.send(
                        HttpRequest.newBuilder(page).timeout(Duration.ofSeconds(10)).build(),
                        HttpResponse.BodyHandlers.ofString());
                assertThat(workbenchPage.statusCode()).as("the workbench page from %s", page).isEqualTo(200);
                assertThat(workbenchPage.body()).contains("<canvas");
                String connection = Files.readString(connectionFile(service));
                site.forwardServiceTo(connection);
                try (Client owner = new Client(http, connection, "owner")) {
                    assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                    exerciseFolderChoicesAndSwitchService(browsers, site, page, starting, other, http);
                    assertThat(owner.ask(2, "stop-service")).isEqualTo("[2 succeeded]");
                    assertThat(service.waitFor(10, TimeUnit.SECONDS)).isTrue();
                }
            } finally {
                stopWorkbench(service);
            }
        }
    }

    private void exerciseFolderChoicesAndSwitchService(PageBrowsers browsers, WorkbenchSite site, URI page,
                                                       ProcessBuilder serving, Path app, HttpClient http) throws Exception {
        Path home = scratch.resolve("other-service");
        ProcessBuilder starting = withTestHome(new ProcessBuilder(serving.command())
                .directory(scratch.toFile()).redirectErrorStream(true)
                .redirectOutput(scratch.resolve("other-service.log").toFile()), home);
        starting.environment().put("JEBOL_WORKBENCH_ORIGINS", site.origin());
        Process service = starting.start();
        try {
            Path file = home.resolve("Library/Application Support/dev.jebol.devtools/service/connection.reb");
            String connection = Files.readString(awaitConnectionFile(service, file));
            try (Client owner = new Client(http, connection, "owner")) {
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                try (AnOperatorAtThePage operator =
                             new AnOperatorAtThePage(browsers, "chrome", site.origin()).opensThePage()) {
                    Script scripts = new Script(operator.browser());
                    String recording = scripts.addPreloadScript(RECORD_SHOWN_TEXT);
                    try {
                        operator.browser().navigate().to(page.toString());
                        waitForShownText(operator, "Choose an app.");
                        clickOnShownText(operator, "Notes");
                        waitForShownText(operator, "From the serving host");
                        checkOpeningFolders(operator);

                        clickOnShownText(operator, "Service URL");
                        waitForShownText(operator, "Connection history");
                        waitForShownText(operator, "ws://" + site.address() + "/jebol-service/");
                        String address = "ws://127.0.0.1:" + Client.field(connection, "port", "\\d+") + "/"
                                + Client.field(connection, "owner", "[0-9A-Fa-f]{64}");
                        operator.types(address);
                        operator.pressesEnter();
                        clickOnShownText(operator, "Other service notes");
                        waitForShownText(operator, "From the other service");
                        waitForHiddenText(operator, "From the serving host");
                    } finally {
                        scripts.removePreloadScript(recording);
                    }
                }
                assertThat(owner.ask(2, "stop-service")).isEqualTo("[2 succeeded]");
                assertThat(service.waitFor(10, TimeUnit.SECONDS)).isTrue();
            }
        } finally {
            stopWorkbench(service);
        }
    }

    private static void checkOpeningFolders(AnOperatorAtThePage operator) {
        clickOnShownText(operator, "Start");
        clickOnShownText(operator, "Open another folder");
        clickOnShownText(operator, "Cancel");
        waitForHiddenText(operator, "Folder on the service machine");
        clickOnShownText(operator, "Open another folder");
        clickOnShownText(operator, "tests/");
        clickOnShownText(operator, "Open");
        waitForShownText(operator, "There is no app.reb");
        waitForShownText(operator, "/tests/");
        waitForShownText(operator, "Folder on the service machine");
        clickOnShownText(operator, "Cancel");

        clickOnShownText(operator, "Open another folder");
        waitForShownText(operator, "Folder on the service machine");
        doubleClickOnShownText(operator, "Open");
        waitForHiddenText(operator, "Folder on the service machine");
        waitForShownText(operator, "From the serving host");

        clickOnShownText(operator, "Start");
        clickOnShownText(operator, "Open another folder");
        waitForShownText(operator, "Folder on the service machine");
        operator.browser().navigate().refresh();
        waitForShownText(operator, "Choose an app.");
        waitForHiddenText(operator, "Folder on the service machine");
        clickOnShownText(operator, "Notes");
        waitForShownText(operator, "From the serving host");
    }

    private static final class WorkbenchSite implements AutoCloseable {
        private final Path site;
        private final ServerSocket listening;
        private volatile URI service;

        WorkbenchSite(Path site) throws IOException {
            this.site = site;
            listening = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"));
            Thread.startVirtualThread(() -> {
                try {
                    while (!listening.isClosed()) {
                        Socket browser = listening.accept();
                        Thread.startVirtualThread(() -> forward(browser));
                    }
                } catch (IOException stopped) {
                    if (!listening.isClosed()) {
                        throw new java.io.UncheckedIOException(stopped);
                    }
                }
            });
        }

        String origin() {
            return "http://" + address();
        }

        String address() {
            return "127.0.0.1:" + listening.getLocalPort();
        }

        void forwardServiceTo(String connection) {
            String port = Client.field(connection, "port", "\\d+");
            String key = Client.field(connection, "owner", "[0-9A-Fa-f]{64}");
            service = URI.create("ws://127.0.0.1:" + port + "/" + key);
        }

        private void forward(Socket browser) {
            try (browser) {
                var input = new BufferedInputStream(browser.getInputStream());
                String line = readLine(input);
                if (line.startsWith("GET /jebol-service/ ")) {
                    forwardWebSocket(line, input, browser);
                } else if (line.startsWith("GET /")) {
                    serveFile(line, input, browser);
                }
            } catch (IOException closed) {
                // Requests already in flight can end when the browser is closed.
            }
        }

        private void serveFile(String request, InputStream input, Socket browser) throws IOException {
            while (!readLine(input).isBlank()) {
                // Consume the remainder of the HTTP request headers.
            }
            String path = URI.create(request.split(" ", 3)[1]).getPath();
            Path file = site.resolve(path.equals("/") ? "index.html" : path.substring(1)).normalize();
            var output = browser.getOutputStream();
            if (!file.startsWith(site) || !Files.isRegularFile(file)) {
                output.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII));
                return;
            }
            output.write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Type: " + contentType(path)
                    + "\r\nContent-Length: " + Files.size(file) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            Files.copy(file, output);
        }

        private static String contentType(String path) {
            if (path.equals("/")) {
                return "text/html";
            }
            return switch (path.substring(path.lastIndexOf('.') + 1)) {
                case "html" -> "text/html";
                case "js" -> "text/javascript";
                case "css" -> "text/css";
                case "json" -> "application/json";
                case "wasm" -> "application/wasm";
                default -> "application/octet-stream";
            };
        }

        private void forwardWebSocket(String request, InputStream input, Socket browser) throws IOException {
            URI upstream = service;
            try (Socket server = new Socket(upstream.getHost(), upstream.getPort())) {
                server.getOutputStream().write(
                        request.replace("/jebol-service/", upstream.getRawPath()).getBytes(StandardCharsets.US_ASCII));
                Thread.startVirtualThread(() -> {
                    try {
                        input.transferTo(server.getOutputStream());
                        server.shutdownOutput();
                    } catch (IOException closed) {
                        // The browser or the upstream closed the connection.
                    }
                });
                server.getInputStream().transferTo(browser.getOutputStream());
            }
        }

        private static String readLine(InputStream input) throws IOException {
            StringBuilder line = new StringBuilder();
            for (int octet; line.length() < 8192 && (octet = input.read()) >= 0; ) {
                line.append((char) octet);
                if (octet == '\n') {
                    return line.toString();
                }
            }
            return "";
        }

        @Override
        public void close() throws IOException {
            listening.close();
        }
    }

    private Path copyBrowserWorkbench() throws IOException {
        Path browser = Files.createDirectory(scratch.resolve("browser workbench"));
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("jebol.browserWorkbench")))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Files.copy(file, browser.resolve(file.getFileName()));
            }
        }
        return browser;
    }

    private static void waitForShownText(AnOperatorAtThePage operator, String text) {
        waitForText(operator, text, true);
    }

    private static void waitForHiddenText(AnOperatorAtThePage operator, String text) {
        waitForText(operator, text, false);
    }

    private static void waitForText(AnOperatorAtThePage operator, String text, boolean shouldShow) {
        new WebDriverWait(operator.browser(), Duration.ofSeconds(25)).withMessage(() ->
                        "the page did not " + (shouldShow ? "show " : "hide ") + text
                                + ". It showed " + ((JavascriptExecutor) operator.browser()).executeScript("""
                                return [innerWidth + 'x' + innerHeight,
                                    ...[...(window.shownText || new Map()).keys()].slice(-15)]
                                    .map(text => text.replace(/(wss?:\\/\\/[^/\\s]+)\\/.*/i, '$1/[path]'));
                                """) + ". Output " + sanitizedPageText(operator.readOutput())
                                + ". Errors " + sanitizedPageText(operator.readErrorOutput())
                                + ". Browser log " + sanitizedPageText(operator.browser().manage().logs()
                                        .get("browser").getAll().stream().map(Object::toString).toList()))
                .until(browser -> shouldShow == Boolean.TRUE.equals(((JavascriptExecutor) browser).executeScript("""
                        return [...(window.shownText || new Map()).keys()].some(text => text.includes(arguments[0]));
                        """, text)));
    }

    private static boolean pressesF5(AnOperatorAtThePage operator, boolean withControl) {
        return Boolean.TRUE.equals(((JavascriptExecutor) operator.browser()).executeScript("""
                const pressed = new KeyboardEvent('keydown', {
                    key: 'F5', code: 'F5', ctrlKey: arguments[0], bubbles: true, cancelable: true
                });
                window.dispatchEvent(pressed);
                return pressed.defaultPrevented;
                """, withControl));
    }

    private static String sanitizedPageText(List<String> lines) {
        return lines.toString().replaceAll("(wss?://[^/\\s]+)/[^\\s]+", "$1/[path]");
    }

    private static void clickOnShownText(AnOperatorAtThePage operator, String text) {
        atShownText(operator, text).click().perform();
    }

    private static void doubleClickOnShownText(AnOperatorAtThePage operator, String text) {
        atShownText(operator, text).doubleClick().perform();
    }

    private static Actions atShownText(AnOperatorAtThePage operator, String text) {
        waitForShownText(operator, text);
        List<?> offset = (List<?>) ((JavascriptExecutor) operator.browser()).executeScript("""
                const screen = document.getElementById('screen');
                const box = screen.getBoundingClientRect();
                const text = arguments[0];
                const [x, y] = window.shownText.get(text) ??
                    [...window.shownText.entries()].find(([label]) => label.startsWith(text))[1];
                const left = Math.round(box.left + x * box.width / screen.width + 5);
                const top = Math.round(box.top + y * box.height / screen.height);
                return [left, top, document.elementFromPoint(left, top)?.id, innerWidth, innerHeight, box.width, box.height];
                """, text);
        assertThat(offset.get(2)).as("what is above the text %s at %s", text, offset).isEqualTo("screen");
        return new Actions(operator.browser()).moveToLocation(
                ((Number) offset.getFirst()).intValue(), ((Number) offset.get(1)).intValue());
    }

    @Test
    @DisplayName("the tools jar sends terminal requests to one service and prints numbered REBOL answers")
    void asksTheServiceFromATerminal() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                total: 40
                total: total + 2
                print ["total" total]
                forever [wait 0.1]
                """);
        Path file = serviceData().resolve("service/connection.reb");
        List<ProcessHandle> started = List.of();
        Process first = startTerminal(tools, app, "set-breakpoint", "main.reb", "3", "--rebol");
        try {
            connectionFile(first);
            started = first.descendants().toList();
            TerminalAnswer point = terminalAnswer(first, "set-breakpoint", "main.reb", "3", "--rebol");
            assertThat(point.status()).as(point.text()).isZero();
            assertThat(point.text()).contains("succeeded pending 3");
            assertThat(started).anyMatch(ProcessHandle::isAlive);
            assertThat(file).isRegularFile();
            String connection = Files.readString(file);
            assertThat(inTerminal(tools, app, "run-app", "timeout", "20", "--rebol").text())
                    .contains("succeeded app-state [paused %main.reb 3");
            assertThat(inTerminal(tools, app, "list-variables", "1", "--rebol").text()).contains("total", "40");
            assertThat(inTerminal(tools, app, "step-over", "timeout", "10", "--rebol").text())
                    .contains("succeeded app-state [paused %main.reb 4");
            assertThat(inTerminal(tools, app, "resume", "until-output", "total 42").text()).contains("total 42");
            TerminalAnswer debugger = inTerminal(tools, scratch, "get-debug-port", app.toString());
            assertThat(debugger.status()).as(debugger.text()).isZero();
            assertThat(debugger.text().strip()).matches("[0-9]+");
            attachEditorTo(Integer.parseInt(debugger.text().strip()));
            assertThat(inTerminal(tools, app, "get-changes", "--rebol").text()).contains("succeeded");
            TerminalAnswer refused = inTerminal(tools, app, "set-breakpoint", "../outside.reb", "3", "--rebol");
            assertThat(refused.status()).isNotZero();
            assertThat(refused.text()).contains("failed reason", "Choose a script in the app");
            assertThat(Files.readString(file).equals(connection)).as("terminal requests reuse one service").isTrue();
        } finally {
            try {
                if (Files.isRegularFile(file)) {
                    TerminalAnswer stopped = inTerminal(tools, scratch, "stop-service", "--rebol");
                    assertThat(stopped.status()).as(stopped.text()).isZero();
                    assertThat(stopped.text()).contains("succeeded");
                    for (ProcessHandle child : started) {
                        child.onExit().get(10, TimeUnit.SECONDS);
                    }
                    assertThat(file).doesNotExist();
                }
            } finally {
                started.forEach(ProcessHandle::destroyForcibly);
                first.destroyForcibly();
            }
        }
    }

    @Test
    @DisplayName("once the service was killed, an app's tests still run and the next request starts another service")
    void goesOnAfterTheServiceWasKilled() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Process service = startCompanion("--service").redirectOutput(scratch.resolve("killed.log").toFile()).start();
        Path file;
        String killed;
        try {
            file = connectionFile(service);
            killed = Files.readString(file);
        } finally {
            List<ProcessHandle> all = Stream.concat(service.descendants(), Stream.of(service.toHandle())).toList();
            all.forEach(ProcessHandle::destroyForcibly);
            for (ProcessHandle each : all) {
                each.onExit().get(10, TimeUnit.SECONDS);
            }
        }
        assertThat(file).content().isEqualTo(killed);

        TerminalAnswer tested = inTerminal(tools, app, "test");
        assertThat(tested.text()).contains("1 passed, 0 failed");
        assertThat(tested.status()).isZero();

        try {
            TerminalAnswer listed = inTerminal(tools, app, "get-changes", "--rebol");
            assertThat(listed.status()).as(listed.text()).isZero();
            assertThat(Files.readString(file)).isNotEqualTo(killed);
        } finally {
            assertThat(inTerminal(tools, scratch, "stop-service", "--rebol").text()).contains("succeeded");
        }
    }

    @Test
    @DisplayName("a foreground terminal app keeps its input and shares its running debugger with the service")
    void sharesAForegroundRun() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Files.writeString(app.resolve("main.reb"), """
                Rebol []
                print "ready for terminal input"
                while [line: input] [print ["received" line]]
                """);
        Path log = scratch.resolve("foreground.log");
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        Process foreground = null;
        try (HttpClient http = HttpClient.newHttpClient()) {
            try (Client owner = new Client(http, Files.readString(connectionFile(service)), "owner")) {
                assertThat(owner.receive("[recent-apps ")).isEqualTo("[recent-apps []]");
                foreground = startTerminal(tools, app, "run", "--screen=window", "--debug-port", "0");
                try (BufferedReader said = foreground.inputReader(StandardCharsets.UTF_8)) {
                    awaitLine(said, "ready for terminal input");
                    assertThat(owner.receive("[recent-apps ")).contains("Notes");
                    assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                    TerminalAnswer debugger = inTerminal(tools, scratch, "get-debug-port", app.toString());
                    assertThat(debugger.status()).as(debugger.text()).isZero();
                    assertThat(debugger.text().strip()).matches("[0-9]+");
                    assertThat(owner.ask(2, "run-app timeout 0")).contains("failed", "already running");
                    foreground.getOutputStream().write("from the terminal\n".getBytes(StandardCharsets.UTF_8));
                    foreground.getOutputStream().flush();
                    awaitLine(said, "received from the terminal");
                    assertThat(owner.ask(3, """
                            get-app-status until-output "received from the terminal" timeout 10"""))
                            .contains("succeeded", "received from the terminal");
                    assertThat(owner.ask(4, """
                            restart-app with-run until-output "ready for terminal input" timeout 15"""))
                            .contains("succeeded", "run 2", "ready for terminal input");
                    awaitLine(said, "ready for terminal input");
                    assertThat(inTerminal(tools, scratch, "get-debug-port", app.toString()).text())
                            .isEqualTo(debugger.text());
                    assertThat(app.resolve("build/jebol/run/open.json")).doesNotExist();
                    assertThat(owner.ask(5, "stop-app")).isEqualTo("[5 succeeded]");
                    assertThat(foreground.waitFor(10, TimeUnit.SECONDS)).isTrue();
                    assertThat(inTerminal(tools, scratch, "get-debug-port", app.toString()).status()).isNotZero();
                }
                assertThat(owner.ask(6, "stop-service")).isEqualTo("[6 succeeded]");
            }
        } finally {
            if (foreground != null) {
                foreground.descendants().forEach(ProcessHandle::destroyForcibly);
                foreground.destroyForcibly();
            }
            service.descendants().forEach(ProcessHandle::destroyForcibly);
            service.destroyForcibly();
        }
    }

    private static void awaitLine(BufferedReader said, String wanted) throws IOException {
        List<String> heard = new ArrayList<>();
        for (String line = said.readLine(); line != null; line = said.readLine()) {
            if (line.equals(wanted)) {
                return;
            }
            heard.add(line);
        }
        throw new AssertionError("Expected " + wanted + " but heard " + heard);
    }

    private record TerminalAnswer(int status, String text) {
    }

    private static void attachEditorTo(int port) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5_000);
            MessageStream stream = new MessageStream(socket.getInputStream(), socket.getOutputStream());
            int sequence = 0;
            for (String command : List.of("initialize", "attach", "configurationDone")) {
                stream.send(Message.empty().with("seq", ++sequence).with("type", "request")
                        .with("command", command).with("arguments", Message.empty()).write());
                Message reply;
                do {
                    reply = stream.read().orElseThrow();
                } while (reply.number("request_seq").orElse(-1) != sequence);
                assertThat(reply.isSet("success")).as("%s: %s", command, reply.write()).isTrue();
            }
        }
    }

    private TerminalAnswer inTerminal(Path tools, Path folder, String... request)
            throws IOException, InterruptedException {
        return terminalAnswer(startTerminal(tools, folder, request), request);
    }

    private Process startTerminal(Path tools, Path folder, String... request) throws IOException {
        List<String> words = new ArrayList<>(List.of(JAVA, "-jar", tools.toString()));
        words.addAll(List.of(request));
        return withTestHome(new ProcessBuilder(words)).directory(folder.toFile()).redirectErrorStream(true).start();
    }

    private static TerminalAnswer terminalAnswer(Process going, String... request)
            throws IOException, InterruptedException {
        try {
            assertThat(going.waitFor(40, TimeUnit.SECONDS)).as("%s", List.of(request)).isTrue();
            return new TerminalAnswer(going.exitValue(), new String(going.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        } finally {
            going.destroyForcibly();
        }
    }

    private Path createNotes(Path tools, Path log) throws IOException, InterruptedException {
        Path app = scratch.resolve("my notes");
        Process create = new ProcessBuilder(JAVA, "-jar", tools.toString(), "new", app.toString(), "--desktop",
                "--title", "Notes", "--id", "dev.jebol.notes").redirectErrorStream(true).redirectOutput(log.toFile()).start();
        assertThat(create.waitFor()).as("%s", Files.readString(log)).isZero();
        return app;
    }

    private static String openRequest(Path app) throws IOException {
        return "open-app %" + app.toRealPath().toUri().getRawPath().replaceFirst("^/([A-Za-z]):/", "/$1/");
    }

    @Test
    @DisplayName("the companion serves one running app to an owner and an LLM on separate sockets")
    void sharesTheRunningApp() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path log = scratch.resolve("service.log");
        Path app = createNotes(tools, log);
        Files.writeString(app.resolve("main.reb"), """
                Rebol [title: "Notes"]
                view/no-wait [add: button "Add" do [view/no-wait [label "Saved"]]]
                print "ready for clicks"
                forever [wait 0.1]
                """);
        Files.writeString(Files.createDirectories(app.resolve(".jebol")).resolve("ai.json"), """
                {"on":true,"allowed":["run","use","code"]}
                """);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        HttpClient http = HttpClient.newHttpClient();
        try {
            Path file = connectionFile(service);
            assertThat(file).as("%s", Files.readString(log)).isRegularFile();
            String connection = Files.readString(file);
            try (Client owner = new Client(http, connection, "owner");
                 Client llm = new Client(http, connection, "llm")) {
                String open = openRequest(app);
                assertThat(owner.ask(1, open)).isEqualTo("[1 succeeded]");
                assertThat(llm.ask(1, open)).isEqualTo("[1 succeeded]");
                assertThat(owner.receive("[llm-connected ")).contains("LLM");
                assertThat(llm.ask(2, "stop-service")).contains("failed", "owner");
                assertThat(llm.ask(3, "evaluate-code {corner: 10x10}")).contains("succeeded", "10x10");
                assertThat(llm.ask(4, "check-dialect draw {box corner 20x20}")).contains("box 10x10 20x20");
                assertThat(llm.ask(5, "run-script {1 + 1}")).contains("succeeded outcome", "2");
                assertThat(llm.ask(6, "describe-word {append}")).contains("APPEND series value");
                assertThat(owner.ask(2, """
                        run-app until-output "ready for clicks" timeout 30""")).contains("succeeded", "ready for clicks");
                assertThat(llm.ask(7, "list-windows")).contains("button name add");
                assertThat(llm.ask(8, """
                        perform-steps {click add expect [sees "Saved"]}""")).contains("succeeded windows", "Saved");
                assertThat(llm.ask(9, "repeat-steps")).contains("failed", "already");
                assertThat(owner.ask(3, "stop-app")).isEqualTo("[3 succeeded]");
                assertThat(llm.ask(10, "leave-app")).isEqualTo("[10 succeeded]");
                assertThat(owner.receive("[llm-disconnected ")).contains("LLM");
                assertThat(owner.ask(4, "stop-service")).isEqualTo("[4 succeeded]");
                assertThat(owner.receive("[service-stopped ")).contains("stop-service");
            }
            assertThat(service.waitFor(10, TimeUnit.SECONDS)).isTrue();
            assertThat(service.exitValue()).isZero();
            assertThat(file).doesNotExist();
        } finally {
            http.shutdownNow();
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    @Test
    @DisplayName("MCP shares one service session for evaluation, language help, dialects and confined scripts")
    void asksForDialectHelp() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path log = scratch.resolve("service.log");
        Path app = createNotes(tools, log);
        Path settings = Files.createDirectories(app.resolve(".jebol")).resolve("ai.json");
        Files.writeString(settings, """
                {"on":true,"allowed":["code"]}
                """);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            Path file = connectionFile(service);
            assertThat(file).as("%s", Files.readString(log)).isRegularFile();
            try (Client owner = new Client(http, Files.readString(file), "owner")) {
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                Process mcp = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(), "mcp"))
                        .directory(app.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
                try (AnLlmsProgram llm = new AnLlmsProgram(mcp.getOutputStream(), mcp.getInputStream())) {
                    llm.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
                    Message drawing = Message.empty().with("name", "draw");
                    assertThat(llm.failureOf("dialect", drawing)).contains("open-app requires run permission");
                    checkRefusals(llm);
                    Files.writeString(settings, """
                            {"on":true,"allowed":["run","code"]}
                            """);
                    assertThat(llm.use("dialect", drawing.with("command", "box")))
                            .startsWith("box: pair! pair! decimal!").doesNotContain("translate:");
                    assertThat(owner.receive("[llm-connected ")).contains("LLM");
                    assertThat(llm.use("dialect", drawing)).contains("box: pair!", "translate: pair!");
                    checkCodeTools(llm, app);
                } finally {
                    if (!mcp.waitFor(10, TimeUnit.SECONDS)) {
                        mcp.destroyForcibly().waitFor();
                    }
                }
                assertThat(mcp.exitValue()).isZero();
                assertThat(owner.receive("[llm-disconnected ")).contains("LLM");
                assertThat(service.isAlive()).as("%s", Files.readString(log)).isTrue();
                String stopped = owner.ask(2, "stop-service");
                assertThat(service.waitFor(10, TimeUnit.SECONDS)).isTrue();
                assertThat(service.exitValue()).as("%s", Files.readString(log)).isZero();
                assertThat(stopped).isEqualTo("[2 succeeded]");
                assertThat(owner.receive("[service-stopped ")).contains("stop-service");
                assertThat(owner.arrivals).isOne();
            }
        } finally {
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    private static void checkRefusals(AnLlmsProgram llm) {
        String denied = "open-app requires run permission";
        Message code = Message.empty().with("code", "1 + 1");
        assertAll(
                () -> assertThat(llm.failureOf("evaluate", code)).contains(denied),
                () -> assertThat(llm.failureOf("word", Message.empty().with("name", "append"))).contains(denied),
                () -> assertThat(llm.failureOf("match", Message.empty().with("name", "draw")
                        .with("code", "box 0x0 2x2"))).contains(denied),
                () -> assertThat(llm.failureOf("run_script", code)).contains(denied));
    }

    private static void checkCodeTools(AnLlmsProgram llm, Path app) throws IOException {
        assertThat(llm.use("evaluate", Message.empty().with("code", """
                print "ready"
                greeting: func ["Greet the caller"] [print "hello"]
                corner: 10x10
                """).with("in", "session").with("wait", 5))).contains("ready", "== 10x10", "pair!");
        assertThat(llm.use("word", Message.empty().with("name", "greeting"))).contains("Greet the caller");
        assertThat(llm.use("match", Message.empty().with("name", "draw").with("in", "session")
                .with("code", "box corner 20x20"))).contains("box 10x10 20x20");
        assertThat(llm.use("run_script", Message.empty().with("code", "print {begun} now")))
                .contains("It failed", "begun", "It was refused: clock.");
        Files.writeString(app.resolve("read it.reb"), """
                Rebol []
                print read/string %note.txt
                6 * 7
                """);
        Files.writeString(Files.createDirectories(app.resolve("notes")).resolve("note.txt"), "shared");
        assertThat(llm.use("run_script", Message.empty().with("script", "read it.reb").with("folder", "notes")
                .with("give", "read").with("wait", 5))).contains("It finished.", "== 42", "shared", "It used: files.");
        assertThat(llm.failureOf("run_script", Message.empty().with("script", "../outside.reb")))
                .contains("inside the app");
        assertThat(llm.failureOf("run_script", Message.empty().with("code", "1").with("folder", "..")))
                .contains("inside the app");
    }

    @Test
    @DisplayName("MCP rejects a different message version before asking the service to open an app")
    void refusesDifferentMessages() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path app = createNotes(tools, scratch.resolve("create.log"));
        Path data = serviceData();
        TheDevtoolsApp host = TheDevtoolsApp.copiedIntoOnTheWholeMachine(Files.createDirectory(scratch.resolve("host")));
        host.answerTo("""
                system/options/data: dirize to-rebol-file {%s}
                """.formatted(data));
        host.load("service.reb");
        assertThat(host.answerTo("""
                messages/version: 73
                service-socket/start
                """)).isEqualTo("#(true)");
        Process mcp = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(), "mcp"))
                .directory(app.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (AnLlmsProgram llm = new AnLlmsProgram(mcp.getOutputStream(), mcp.getInputStream())) {
            llm.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
            var answer = CompletableFuture.supplyAsync(() -> llm.failureOf("dialect", Message.empty().with("name", "draw")));
            while (!answer.isDone()) {
                host.answerTo("service-socket/take-turn");
            }
            assertThat(answer.join()).contains("message version 73");
            assertThat(host.answerTo("empty? app-files/opened")).isEqualTo("#(true)");
        } finally {
            host.answerTo("service-socket/close-listener");
            mcp.destroy();
            mcp.waitFor();
        }
    }

    @Test
    @DisplayName("MCP sees, paints and uses the service's running app and repeats its steps after a restart")
    void usesTheServicesWindows() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path log = scratch.resolve("service.log");
        Path app = createNotes(tools, log);
        Files.writeString(app.resolve("main.reb"), """
                Rebol [title: "Notes"]
                view/no-wait [
                    Title "Notes"
                    entry: field
                    add: button "Save" do [
                        note: get-face entry
                        print ["saved" note]
                        view/no-wait compose [Title "Saved" label (note)]
                    ]
                ]
                print "ready for notes"
                forever [wait 0.1]
                """);
        Files.writeString(Files.createDirectories(app.resolve(".jebol")).resolve("ai.json"), """
                {"on":true,"allowed":["run","use"]}
                """);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            Path file = connectionFile(service);
            assertThat(file).as("%s", Files.readString(log)).isRegularFile();
            try (Client owner = new Client(http, Files.readString(file), "owner")) {
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                String begun = owner.ask(2, """
                        run-app until-output "ready for notes" timeout 30""");
                assertThat(begun).as(() -> readLog(log)).contains("succeeded", "ready for notes");
                Process mcp = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(), "mcp"))
                        .directory(app.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
                try (AnLlmsProgram llm = new AnLlmsProgram(mcp.getOutputStream(), mcp.getInputStream())) {
                    llm.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
                    Message textOnly = Message.empty().with("picture", "no");
                    assertAll(
                            () -> assertThat(llm.use("see_app", textOnly)).contains("field entry", "button add"),
                            () -> assertThat(llm.failureOf("use_app", Message.empty())).contains("nothing to repeat"));
                    assertThat(llm.use("use_app", Message.empty().with("steps", """
                            fill entry "Ada"
                            """))).contains("Done in", "Ada");
                    assertThat(llm.use("use_app", Message.empty().with("steps", """
                            click add
                            expect [sees "Ada"]
                            """))).contains("Done in", "Window 2", "Run 1 is going on", "saved Ada");
                    assertThat(llm.use("check_app", Message.empty().with("wait", 0))).contains("Nothing was printed.");
                    assertThat(llm.failureOf("use_app", Message.empty())).contains("were done in this run already");
                    assertThat(llm.failureOf("use_app", Message.empty().with("steps", """
                            expect [sees "Ada"]
                            click "Nowhere"
                            """))).contains("line 2", "Nowhere");
                    List<Message> parts = llm.ask("tools/call", Message.empty().with("name", "see_app")
                            .with("arguments", Message.empty().with("window", 2))).parts("content");
                    assertThat(parts).hasSize(2);
                    assertThat(parts.getLast().text("mimeType")).contains("image/png");
                    assertThat(parts.getLast().text("data").orElseThrow()).startsWith("iVBORw0KGgo");
                    assertThat(owner.ask(3, """
                            restart-app until-output "ready for notes" timeout 30""")).contains("succeeded", "ready for notes");
                    assertThat(llm.use("use_app", Message.empty())).contains("Done in", "Window 2", "Ada");
                } finally {
                    if (!mcp.waitFor(10, TimeUnit.SECONDS)) {
                        mcp.destroyForcibly().waitFor();
                    }
                }
                assertThat(mcp.exitValue()).isZero();
                assertThat(owner.ask(4, "stop-service")).isEqualTo("[4 succeeded]");
            }
        } finally {
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    private AnLlmsProgram connectLlm(Path tools, Path app) throws IOException {
        Process mcp = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(), "mcp"))
                .directory(app.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        AnLlmsProgram llm = new AnLlmsProgram(mcp.getOutputStream(), mcp.getInputStream());
        llm.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
        return llm;
    }

    @Test
    @DisplayName("an LLM that connects again stops the app it ran before, all of its processes end, and a save does not bring it back")
    void stopsTheRunOfItsEarlierConnection() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path log = scratch.resolve("service.log");
        Path app = createNotes(tools, log);
        String script = """
                Rebol [title: "Notes"]
                serving: open tcp://:0
                view/no-wait [label "Ready"]
                print "ready for notes"
                forever [wait [serving 0.1]]
                """;
        Files.writeString(app.resolve("main.reb"), script);
        Files.writeString(Files.createDirectories(app.resolve(".jebol")).resolve("ai.json"), """
                {"on":true,"allowed":["run"]}
                """);
        Message ready = Message.empty().with("until", "ready for notes").with("wait", 20);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            Path file = connectionFile(service);
            assertThat(file).as("%s", Files.readString(log)).isRegularFile();
            List<ProcessHandle> before = service.descendants().toList();
            try (AnLlmsProgram first = connectLlm(tools, app)) {
                assertThat(first.use("run_app", ready)).contains("ready for notes");
            }
            List<ProcessHandle> started = service.descendants().filter(each -> !before.contains(each)).toList();
            assertThat(started).isNotEmpty();
            try (AnLlmsProgram second = connectLlm(tools, app)) {
                assertThat(second.use("run_app", ready)).doesNotContain("already running");
                assertThat(second.use("stop_app")).contains("The app is stopped");
            }
            for (ProcessHandle each : started) {
                each.onExit().get(15, TimeUnit.SECONDS);
            }
            Files.writeString(app.resolve("main.reb"), script + "\n");
            try (Client owner = new Client(http, Files.readString(file), "owner")) {
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                assertThat(owner.ask(2, "get-app-status timeout 0")).contains("app-state [ended");
                assertThat(owner.ask(3, "stop-service")).isEqualTo("[3 succeeded]");
            }
        } finally {
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    @Test
    @DisplayName("MCP joins, debugs and tests the service app and only stops a run it started")
    void managesTheServiceApp() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path log = scratch.resolve("service.log");
        Path app = createNotes(tools, log);
        Files.writeString(app.resolve("main.reb"), """
                Rebol [title: "Notes"]
                label-text: "Ready"
                view/no-wait [label label-text]
                print "ready for notes"
                forever [wait 0.1]
                """);
        Files.writeString(Files.createDirectories(app.resolve("tests")).resolve("notes.reb"), """
                Rebol []
                test "ready label" [expect [sees "Ready"]]
                """);
        Files.writeString(Files.createDirectories(app.resolve(".jebol")).resolve("ai.json"), """
                {"on":true,"allowed":["run","use","code","debug","test"]}
                """);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            Path file = connectionFile(service);
            assertThat(file).as("%s", Files.readString(log)).isRegularFile();
            try (Client owner = new Client(http, Files.readString(file), "owner")) {
                assertThat(owner.ask(1, openRequest(app))).isEqualTo("[1 succeeded]");
                String begun = owner.ask(2, """
                        run-app until-output "ready for notes" timeout 30""");
                assertThat(begun).as(() -> readLog(log)).contains("succeeded", "ready for notes");
                Process mcp = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(), "mcp"))
                        .directory(app.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
                try (AnLlmsProgram llm = new AnLlmsProgram(mcp.getOutputStream(), mcp.getInputStream())) {
                    llm.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
                    Message empty = Message.empty();
                    Message ready = empty.with("until", "ready for notes").with("wait", 20);
                    assertThat(llm.use("run_app", ready)).contains("already running", "ready for notes");
                    assertThat(llm.use("check_app", empty.with("wait", 0))).contains("going on", "Nothing was printed");
                    Message fileLine = empty.with("file", "main.reb").with("line", 4);
                    assertThat(llm.use("set_breakpoint", fileLine)).contains("main.reb", "4");
                    assertThat(owner.ask(3, """
                            restart-app timeout 15""")).contains("succeeded", "paused", "%main.reb 4");
                    assertThat(llm.use("look", empty)).contains("main.reb line 4", "label-text", "Ready");
                    assertThat(llm.use("look", empty.with("value", "label-text"))).contains("Ready");
                    assertThat(llm.use("clear_breakpoints", fileLine)).contains("breakpoint");
                    assertThat(llm.use("resume", ready.with("how", "on"))).contains("ready for notes");
                    assertThat(llm.use("test_app", empty.with("file", "tests/notes.reb").with("name", "ready label")))
                            .contains("1 passed", "ready label");
                    assertThat(llm.use("stop_app")).contains("The app goes on");
                    assertThat(owner.ask(4, "get-app-status")).contains("app-state [running");
                    assertThat(owner.ask(5, "stop-app")).isEqualTo("[5 succeeded]");
                    assertThat(llm.use("run_app", ready)).contains("ready for notes").doesNotContain("already running");
                    assertThat(llm.use("stop_app")).contains("The app is stopped");
                    assertThat(owner.ask(6, "get-app-status timeout 0")).contains("app-state [ended");
                } finally {
                    if (!mcp.waitFor(10, TimeUnit.SECONDS)) {
                        mcp.destroyForcibly().waitFor();
                    }
                }
                assertThat(mcp.exitValue()).isZero();
                assertThat(owner.ask(7, "stop-service")).isEqualTo("[7 succeeded]");
            }
        } finally {
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    @Test
    @DisplayName("MCP creates and packages apps through the service using the relevant app's permissions")
    void createsAndPackagesThroughTheService() throws Exception {
        Path tools = copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Path log = scratch.resolve("service.log");
        Path app = createNotes(tools, log);
        Path newApp = app.resolve("notes web");
        Path settings = Files.createDirectories(app.resolve(".jebol")).resolve("ai.json");
        Files.writeString(settings, """
                {"on":true,"allowed":["package"]}
                """);
        Process service = startCompanion("--service").redirectOutput(log.toFile()).start();
        try {
            assertThat(connectionFile(service)).as("%s", Files.readString(log)).isRegularFile();
            Process mcp = withTestHome(new ProcessBuilder(JAVA, "-jar", tools.toString(), "mcp"))
                    .directory(app.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try (AnLlmsProgram llm = new AnLlmsProgram(mcp.getOutputStream(), mcp.getInputStream())) {
                llm.shakeHands(AnLlmsProgram.NEWEST_WITH_HANDSHAKE);
                Message request = Message.empty().with("folder", "notes web").with("platforms", "web");
                assertThat(llm.failureOf("new_app", request.with("title", "Notes on the web")))
                        .contains("open-app requires run permission");
                assertThat(newApp).doesNotExist();
                Files.writeString(settings, """
                        {"on":true,"allowed":["run","package"]}
                        """);
                assertThat(llm.use("new_app", request.with("title", "Notes on the web"))).contains("notes web");
                assertThat(newApp.resolve("app.reb")).isRegularFile();
                Path targetSettings = Files.createDirectories(newApp.resolve(".jebol")).resolve("ai.json");
                Files.writeString(targetSettings, """
                        {"on":true,"allowed":["package"]}
                        """);
                assertThat(llm.failureOf("package_app", request)).contains("open-app requires run permission");
                Files.writeString(targetSettings, """
                        {"on":true,"allowed":["run","package"]}
                        """);
                assertThat(llm.use("package_app", request)).contains("made the site in", "notes web");
            } finally {
                if (!mcp.waitFor(10, TimeUnit.SECONDS)) {
                    mcp.destroyForcibly().waitFor();
                }
            }
            assertThat(mcp.exitValue()).isZero();
        } finally {
            service.descendants().forEach(ProcessHandle::destroy);
            service.destroy();
            service.waitFor();
        }
    }

    private static String readLog(Path log) {
        try {
            return Files.readString(log);
        } catch (IOException unreadable) {
            return unreadable.toString();
        }
    }

    private Path serviceData() {
        return testDataHome().resolve("dev.jebol.devtools");
    }

    private Path connectionFile(Process service) throws InterruptedException {
        return awaitConnectionFile(service, serviceData().resolve("service/connection.reb"));
    }

    private static Path awaitConnectionFile(Process service, Path file) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!Files.exists(file) && System.nanoTime() < deadline) {
            if (service.waitFor(50, TimeUnit.MILLISECONDS)) {
                break;
            }
        }
        return file;
    }

    private static final class Client implements WebSocket.Listener, AutoCloseable {
        private final WebSocket socket;
        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private int arrivals;
        private final StringBuilder partial = new StringBuilder();

        Client(HttpClient http, String connection, String role) {
            String port = field(connection, "port", "\\d+");
            String key = field(connection, role, "[0-9A-Fa-f]{64}");
            URI address = URI.create("ws://127.0.0.1:" + port + "/" + key);
            socket = http.newWebSocketBuilder().buildAsync(address, this).join();
        }

        private static String field(String connection, String name, String pattern) {
            Matcher field = Pattern.compile("""
                    %s\\s+[{"]?(%s)""".formatted(name, pattern)).matcher(connection);
            assertThat(field.find()).as(name).isTrue();
            return field.group(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket source, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                messages.add(partial.toString());
                partial.setLength(0);
            }
            return WebSocket.Listener.super.onText(source, data, last);
        }

        String ask(int number, String command) throws InterruptedException {
            socket.sendText("[" + number + " " + command + "]", true).join();
            return receive("[" + number + " ");
        }

        @Override
        public CompletionStage<?> onClose(WebSocket source, int status, String reason) {
            messages.add("closed " + status + " " + reason);
            return WebSocket.Listener.super.onClose(source, status, reason);
        }

        String receive(String prefix) throws InterruptedException {
            String message;
            do {
                message = messages.poll(35, TimeUnit.SECONDS);
                assertThat(message).as("waiting for %s", prefix).isNotNull();
                if (message.startsWith("closed ")) {
                    return message;
                }
                if (message.startsWith("[llm-connected ")) {
                    arrivals++;
                }
            } while (!message.startsWith(prefix));
            return message;
        }

        @Override
        public void close() {
            socket.abort();
        }
    }

    @Test
    @DisplayName("the installed app entry serves the workbench on the shared service and leaves it running on close")
    void startsTheWindowAndEndsWithIt() throws Exception {
        copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Process companion = startCompanion("--screen=web").start();
        try (BufferedReader said = companion.inputReader(StandardCharsets.UTF_8);
             HttpClient http = HttpClient.newHttpClient()) {
            String address = readAddress(said);

            HttpResponse<String> page = http.send(
                    HttpRequest.newBuilder(URI.create(address)).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(page.statusCode()).isEqualTo(200);

            try (InputStream paint = watchPage(http, URI.create(address))) {
                assertThat(paint.read()).isEqualTo(':');
                Path connection = connectionFile(companion);
                List<String> startup = new ArrayList<>();
                while (said.ready()) {
                    startup.add(said.readLine());
                }
                assertThat(connection).as("the workbench printed %s. Service log %s",
                        startup, readLog(serviceData().resolve("service.log"))).isRegularFile();
                try (Client owner = new Client(http, Files.readString(connection), "owner")) {
                    assertThat(owner.receive("[permissions ")).isEqualTo("[permissions all]");
                    windowOf(companion).destroy();
                    assertThat(companion.waitFor(10, TimeUnit.SECONDS)).isTrue();
                    assertThat(owner.ask(1, "list-dir %/")).startsWith("[1 succeeded");
                }
            }
            try (Stream<Path> left = Files.list(scratch.resolve("temporary"))) {
                assertThat(left.map(Path::getFileName).map(Path::toString))
                        .noneMatch(name -> name.startsWith("jebol-devtools-app"));
            }
        } finally {
            stopCompanionAndItsService(companion);
        }
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows ends a program outright, with no word to it first")
    @DisplayName("told to end, it ends the window's app first")
    void endsTheWindowWhenToldToEnd() throws Exception {
        copyJar("jebol.devtoolsJar", "jebol-devtools.jar");
        Process companion = startCompanion("--screen=web").start();
        try (BufferedReader said = companion.inputReader(StandardCharsets.UTF_8)) {
            readAddress(said);
            ProcessHandle window = windowOf(companion);

            companion.destroy();
            companion.waitFor();

            assertThat(window.isAlive()).isFalse();
        } finally {
            stopCompanionAndItsService(companion);
        }
    }

    private void stopCompanionAndItsService(Process companion) throws Exception {
        try {
            Path connection = serviceData().resolve("service/connection.reb");
            if (Files.isRegularFile(connection)) {
                try (HttpClient http = HttpClient.newHttpClient();
                     Client owner = new Client(http, Files.readString(connection), "owner")) {
                    assertThat(owner.ask(1, "stop-service")).isEqualTo("[1 succeeded]");
                }
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (Files.exists(connection) && System.nanoTime() < deadline) {
                    Thread.sleep(50);
                }
                assertThat(connection).doesNotExist();
            }
        } finally {
            stopWorkbench(companion);
        }
    }

    @Test
    @DisplayName("without it, it says which jar must be beside it")
    void saysWhatIsMissing() throws Exception {
        Process alone = startCompanion().start();

        String said = new String(alone.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertThat(alone.waitFor()).isEqualTo(1);
        assertThat(said).contains("runs with jebol-devtools.jar beside it").doesNotContain("Exception");
    }
}
