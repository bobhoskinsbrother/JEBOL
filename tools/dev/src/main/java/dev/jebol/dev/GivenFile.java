package dev.jebol.dev;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

record GivenFile(String content, byte[] contents) {

    private static final int OK = 200;
    private static final int NOT_MODIFIED = 304;
    private static final int OF_A_LENGTH_NOT_KNOWN_YET = 0;
    private static final int NO_BODY = -1;
    private static final int SMALLEST_TO_COMPRESS = 1024;
    private static final String GZIP = "gzip";
    private static final Pattern GETS_SMALLER = Pattern.compile("text/.*|application/(json|manifest|wasm).*|image/svg.*|font/ttf");
    private static final Pattern REFUSES_GZIP = Pattern.compile("gzip\\s*;\\s*q=0(\\.0*)?");

    void answer(HttpExchange exchange) throws IOException {
        String name = "W/\"" + WatchedFiles.checksum(contents) + '"';
        Headers headers = exchange.getResponseHeaders();
        headers.set("Cache-Control", "no-cache");
        headers.set("ETag", name);
        headers.set("Vary", "Accept-Encoding");
        if (listWords(exchange, "If-None-Match").anyMatch(name::equals)) {
            exchange.sendResponseHeaders(NOT_MODIFIED, NO_BODY);
            return;
        }
        headers.set("Content-Type", content);
        headers.set("X-Content-Type-Options", "nosniff");
        if (exchange.getRequestMethod().equals("HEAD")) {
            headers.set("Content-Length", Integer.toString(contents.length));
            exchange.sendResponseHeaders(OK, NO_BODY);
        } else if (getsSmaller() && readsGzip(exchange)) {
            sendCompressed(exchange);
        } else {
            exchange.sendResponseHeaders(OK, contents.length == 0 ? NO_BODY : contents.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(contents);
            }
        }
    }

    private void sendCompressed(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Content-Encoding", GZIP);
        exchange.sendResponseHeaders(OK, OF_A_LENGTH_NOT_KNOWN_YET);
        try (OutputStream out = new QuickGzip(exchange.getResponseBody())) {
            out.write(contents);
        }
    }

    private boolean getsSmaller() {
        return contents.length >= SMALLEST_TO_COMPRESS && GETS_SMALLER.matcher(content).matches();
    }

    private static boolean readsGzip(HttpExchange exchange) {
        return listWords(exchange, "Accept-Encoding")
                .anyMatch(word -> word.startsWith(GZIP) && !REFUSES_GZIP.matcher(word).matches());
    }

    private static Stream<String> listWords(HttpExchange exchange, String header) {
        return Optional.ofNullable(exchange.getRequestHeaders().getFirst(header)).stream()
                .flatMap(words -> Arrays.stream(words.split(","))).map(String::strip);
    }

    private static final class QuickGzip extends GZIPOutputStream {

        private QuickGzip(OutputStream out) throws IOException {
            super(out);
            def.setLevel(Deflater.BEST_SPEED);
        }
    }
}
