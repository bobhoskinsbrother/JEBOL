package dev.jebol.dev;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import dev.jebol.application.FilesBesideUrlScript;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class DevServer implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final String LOOPBACK_NAME = "127.0.0.1";
    private static final Set<String> READING = Set.of("GET", "HEAD");
    private static final Set<String> SITES_OF_OUR_OWN = Set.of("same-origin", "none");
    private static final String TOP = "/";
    private static final String CHANGES = "/jebol-dev/changes";
    private static final String START = "start=";
    private static final String EDITOR = "/jebol-dev/editor";
    private static final String PAGE = "page=";
    private static final byte[] LISTENING = ": listening\n\n".getBytes(StandardCharsets.UTF_8);
    private static final String PAGE_CONTENT = "text/html; charset=utf-8";
    private static final String UNKNOWN_CONTENT = "application/octet-stream";
    private static final Map<String, String> CONTENT_BY_ENDING = Map.ofEntries(
            Map.entry("reb", "text/plain; charset=utf-8"),
            Map.entry("r3", "text/plain; charset=utf-8"),
            Map.entry("r", "text/plain; charset=utf-8"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("html", PAGE_CONTENT),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "text/javascript; charset=utf-8"),
            Map.entry("json", "application/json"),
            Map.entry("webmanifest", "application/manifest+json"),
            Map.entry("wasm", "application/wasm"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("ttf", "font/ttf"));

    private final HttpServer server;
    private final ExecutorService serving = Executors.newVirtualThreadPerTaskExecutor();
    private final ServedFolder folder;
    private final WatchedFiles watched;
    private final Optional<ServedApp> elsewhere;
    private final Set<Integer> portsKnownBy = ConcurrentHashMap.newKeySet();

    private interface MakesServedApp {

        Optional<ServedApp> make(WatchedFiles watched) throws IOException;
    }

    private DevServer(HttpServer server, ServedFolder folder, WatchedFiles watched, Optional<ServedApp> elsewhere) {
        this.server = server;
        this.folder = folder;
        this.watched = watched;
        this.elsewhere = elsewhere;
        portsKnownBy.add(port());
    }

    public static DevServer serve(Path folder, int port) throws IOException {
        return start(ServedFolder.at(folder), watched -> Optional.empty(), port);
    }

    static DevServer servePage(Path folder, Path site, int port) throws IOException {
        return servePage(folder, site, Optional.empty(), port);
    }

    static DevServer servePage(Path folder, Path site, Optional<EditorsPages> editorsPages, int port)
            throws IOException {
        return start(ServedFolder.givenTo("web", folder),
                watched -> Optional.of(DevSite.at(site, watched, editorsPages)), port);
    }

    static DevServer servePhone(Path folder, int port) throws IOException {
        return start(ServedFolder.givenTo("android", folder),
                watched -> Optional.of(new FilesForPhone(watched)), port);
    }

    static DevServer serveSimulator(Path folder, int port) throws IOException {
        return serveSimulator(folder, Optional.empty(), port);
    }

    static DevServer serveSimulator(Path folder, Optional<EditorsPages> editorsPages, int port) throws IOException {
        return start(ServedFolder.givenTo("ios", folder),
                watched -> Optional.of(new FilesForSimulator(watched, editorsPages)), port);
    }

    void closeDebuggedPages() {
        editorsPages().ifPresent(EditorsPages::closeAll);
    }

    static DevServer holdPage(Path folder, Path site, EditorsPages editorsPages, int port) throws IOException {
        return open(ServedFolder.givenTo("web", folder),
                watched -> Optional.of(DevSite.at(site, watched, Optional.of(editorsPages))), port);
    }

    void beginAnswering() {
        server.start();
    }

    private static DevServer start(ServedFolder served, MakesServedApp app, int port) throws IOException {
        DevServer opened = open(served, app, port);
        opened.beginAnswering();
        return opened;
    }

    private static DevServer open(ServedFolder served, MakesServedApp app, int port) throws IOException {
        WatchedFiles watched = new WatchedFiles(served);
        try {
            Optional<ServedApp> elsewhere = app.make(watched);
            HttpServer listening = HttpServer.create(
                    new InetSocketAddress(InetAddress.getByAddress(LOOPBACK_NAME, LOOPBACK), port), 0);
            DevServer opened = new DevServer(listening, served, watched, elsewhere);
            listening.createContext(TOP, opened::answer);
            listening.setExecutor(opened.serving);
            return opened;
        } catch (IOException | IllegalArgumentException notStarted) {
            watched.close();
            throw notStarted;
        }
    }

    void startPagesAgain() {
        pages().ifPresent(OpenPages::startAgain);
    }

    void showProblem(String problem) {
        pages().ifPresent(open -> open.showProblem(problem));
    }

    private Optional<OpenPages> pages() {
        return elsewhere.flatMap(ServedApp::pages);
    }

    private Optional<EditorsPages> editorsPages() {
        return elsewhere.flatMap(ServedApp::editorsPages);
    }

    void allowPhonesPort(int port) {
        portsKnownBy.add(port);
    }

    public void reportChangesTo(Consumer<List<String>> report) {
        watched.reportTo(report);
    }

    void lookForChanges() {
        watched.lookNow();
    }

    void beginRun() {
        watched.beginRun();
    }

    void watch(String name) {
        folder.locate(name).ifPresent(file -> {
            try {
                watched.read(file);
            } catch (IOException unreadable) {
                throw new UncheckedIOException(unreadable);
            }
        });
    }

    Optional<byte[]> readNow(String name) {
        try {
            Optional<Path> file = folder.locate(name).filter(folder::isServed);
            return file.isPresent() ? Optional.of(Files.readAllBytes(file.get())) : Optional.empty();
        } catch (IOException gone) {
            return Optional.empty();
        }
    }

    FilesBesideUrlScript.LocalUse filesUsedHere() {
        return new FilesBesideUrlScript.LocalUse() {

            @Override
            public void wasRead(String hostPath, byte[] contents) {
                watched.wasRead(Path.of(hostPath), contents);
            }

            @Override
            public void willChange(String hostPath) {
                watched.willChange(Path.of(hostPath));
            }
        };
    }

    public String address() {
        return "http://" + LOOPBACK_NAME + ":" + port() + "/";
    }

    public String addressOf(String name) {
        return address() + encode(name);
    }

    @Override
    public void close() throws IOException {
        server.stop(0);
        serving.shutdownNow();
        watched.close();
    }

    Optional<Path> findFile(String url, Path folderAsNamed) {
        try {
            return url.startsWith(address())
                    ? Optional.of(folderAsNamed.resolve(new URI(url).getPath().substring(TOP.length())))
                    : Optional.empty();
        } catch (URISyntaxException | InvalidPathException unnameable) {
            return Optional.empty();
        }
    }

    static String encode(String name) {
        try {
            return new URI(null, null, "/" + name, null).toASCIIString().substring(1);
        } catch (URISyntaxException impossible) {
            throw new IllegalArgumentException(impossible);
        }
    }

    int port() {
        return server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!isFromThisMachinesOwn(exchange.getRequestHeaders())) {
                refuse(exchange, 403, "this server is for this machine alone");
            } else if (editorsPages().isPresent() && exchange.getRequestURI().getPath().equals(EDITOR)) {
                connectToEditor(exchange, editorsPages().get());
            } else if (!READING.contains(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", String.join(", ", "GET", "HEAD"));
                refuse(exchange, 405, "this server only hands files over");
            } else if (pages().isPresent() && exchange.getRequestURI().getPath().equals(CHANGES)) {
                tellOfChanges(exchange, pages().get());
            } else {
                giveFile(exchange);
            }
        }
    }

    private static void tellOfChanges(HttpExchange exchange, OpenPages pages) throws IOException {
        String start = readQuery(exchange, START);
        streamEvents(exchange, page -> pages.tell(start, page));
    }

    private static String readQuery(HttpExchange exchange, String name) {
        String asked = Optional.ofNullable(exchange.getRequestURI().getQuery()).orElse("");
        return asked.startsWith(name) ? asked.substring(name.length()) : asked;
    }

    private interface WritesEvents {

        void writeTo(OutputStream page) throws IOException, InterruptedException;
    }

    private static void streamEvents(HttpExchange exchange, WritesEvents events) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream page = exchange.getResponseBody()) {
            page.write(LISTENING);
            page.flush();
            events.writeTo(page);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private static void connectToEditor(HttpExchange exchange, EditorsPages pages) throws IOException {
        String page = readQuery(exchange, PAGE);
        if (exchange.getRequestMethod().equals("GET") && pages.awaits(page)) {
            streamEvents(exchange, stream -> pages.tell(page, stream));
        } else if (exchange.getRequestMethod().equals("POST")) {
            hearPage(exchange, pages, page);
        } else {
            refuse(exchange, 404, "no such page is open");
        }
    }

    private static void hearPage(HttpExchange exchange, EditorsPages pages, String page) throws IOException {
        String said = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        try {
            if (pages.hear(page, said)) {
                exchange.sendResponseHeaders(204, -1);
            } else {
                refuse(exchange, 404, "no such page is open");
            }
        } catch (IllegalArgumentException unread) {
            refuse(exchange, 400, unread.getMessage());
        }
    }

    private boolean isFromThisMachinesOwn(Headers headers) {
        String host = Optional.ofNullable(headers.getFirst("Host")).orElse("").toLowerCase(Locale.ROOT);
        String asker = headers.getFirst("Sec-Fetch-Site");
        return portsKnownBy.stream()
                .anyMatch(port -> host.equals(LOOPBACK_NAME + ":" + port) || host.equals("localhost:" + port))
                && (asker == null || SITES_OF_OUR_OWN.contains(asker));
    }

    private void giveFile(HttpExchange exchange) throws IOException {
        String asked = exchange.getRequestURI().getPath();
        Optional<byte[]> contents;
        try {
            contents = read(asked);
        } catch (IOException unreadable) {
            refuse(exchange, 500, asked + " could not be read: " + unreadable.getMessage());
            return;
        }
        if (contents.isEmpty()) {
            refuse(exchange, 404, "there is no " + asked);
            return;
        }
        new GivenFile(asked.equals(TOP) ? PAGE_CONTENT : contentOf(asked), contents.get()).answer(exchange);
    }

    private Optional<byte[]> read(String asked) throws IOException {
        if (elsewhere.isPresent()) {
            return elsewhere.get().read(asked.substring(TOP.length()));
        }
        Optional<Path> file = folder.locate(asked);
        return file.isPresent() ? watched.read(file.get()) : Optional.empty();
    }

    private static void refuse(HttpExchange exchange, int status, String why) throws IOException {
        byte[] body = (why + "\n").getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "text/plain; charset=utf-8");
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        if (exchange.getRequestMethod().equals("HEAD")) {
            headers.set("Content-Length", Integer.toString(body.length));
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static String contentOf(String path) {
        String ending = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return CONTENT_BY_ENDING.getOrDefault(ending, UNKNOWN_CONTENT);
    }
}
