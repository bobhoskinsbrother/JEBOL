package org.jebol.dev;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.jebol.application.FilesBesideUrlScript;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class DevServer implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final String LOOPBACK_NAME = "127.0.0.1";
    private static final Set<String> READING = Set.of("GET", "HEAD");
    private static final Set<String> SITES_OF_OUR_OWN = Set.of("same-origin", "none");
    private static final String UNKNOWN_CONTENT = "application/octet-stream";
    private static final Map<String, String> CONTENT_BY_ENDING = Map.ofEntries(
            Map.entry("reb", "text/plain; charset=utf-8"),
            Map.entry("r3", "text/plain; charset=utf-8"),
            Map.entry("r", "text/plain; charset=utf-8"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("html", "text/html; charset=utf-8"),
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

    private DevServer(HttpServer server, ServedFolder folder, WatchedFiles watched) {
        this.server = server;
        this.folder = folder;
        this.watched = watched;
    }

    public static DevServer serve(Path folder, int port) throws IOException {
        ServedFolder served = ServedFolder.at(folder);
        HttpServer listening = HttpServer.create(
                new InetSocketAddress(InetAddress.getByAddress(LOOPBACK_NAME, LOOPBACK), port), 0);
        DevServer started = new DevServer(listening, served, new WatchedFiles(served));
        listening.createContext("/", started::answer);
        listening.setExecutor(started.serving);
        listening.start();
        return started;
    }

    public void reportChangesTo(Consumer<List<String>> report) {
        watched.reportTo(report);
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

    private static String encode(String name) {
        try {
            return new URI(null, null, "/" + name, null).toASCIIString().substring(1);
        } catch (URISyntaxException impossible) {
            throw new IllegalArgumentException(impossible);
        }
    }

    private int port() {
        return server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!isFromThisMachinesOwn(exchange.getRequestHeaders())) {
                refuse(exchange, 403, "this server is for this machine alone");
            } else if (!READING.contains(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", String.join(", ", "GET", "HEAD"));
                refuse(exchange, 405, "this server only hands files over");
            } else {
                giveFile(exchange);
            }
        }
    }

    private boolean isFromThisMachinesOwn(Headers headers) {
        String host = Optional.ofNullable(headers.getFirst("Host")).orElse("").toLowerCase(Locale.ROOT);
        String site = headers.getFirst("Sec-Fetch-Site");
        return (host.equals(LOOPBACK_NAME + ":" + port()) || host.equals("localhost:" + port()))
                && (site == null || SITES_OF_OUR_OWN.contains(site));
    }

    private void giveFile(HttpExchange exchange) throws IOException {
        String asked = exchange.getRequestURI().getPath();
        Optional<Path> file = folder.locate(asked);
        Optional<byte[]> contents;
        try {
            contents = file.isPresent() ? watched.read(file.get()) : Optional.empty();
        } catch (IOException unreadable) {
            refuse(exchange, 500, asked + " could not be read: " + unreadable.getMessage());
            return;
        }
        if (contents.isEmpty()) {
            refuse(exchange, 404, "there is no " + asked);
            return;
        }
        respond(exchange, 200, contentOf(asked), contents.get());
    }

    private static void refuse(HttpExchange exchange, int status, String why) throws IOException {
        respond(exchange, status, "text/plain; charset=utf-8", (why + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static void respond(HttpExchange exchange, int status, String content, byte[] body) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", content);
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        if (exchange.getRequestMethod().equals("HEAD")) {
            headers.set("Content-Length", Integer.toString(body.length));
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static String contentOf(String path) {
        String ending = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return CONTENT_BY_ENDING.getOrDefault(ending, UNKNOWN_CONTENT);
    }
}
