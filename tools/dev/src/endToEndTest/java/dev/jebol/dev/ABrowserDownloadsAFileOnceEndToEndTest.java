package dev.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class ABrowserDownloadsAFileOnceEndToEndTest {

    private static final String LONG_SCRIPT = "Rebol []\n" + "print {the same line}\n".repeat(500);

    @TempDir
    Path directory;

    private final HttpClient browser = HttpClient.newHttpClient();
    private final BlockingQueue<String> changed = new LinkedBlockingQueue<>();
    private DevServer server;

    @BeforeEach
    void serve() throws IOException {
        for (String name : List.of("main.reb", "program.wasm", "photo.png")) {
            Files.writeString(directory.resolve(name), LONG_SCRIPT);
        }
        Files.writeString(directory.resolve("other.reb"), "Rebol []");
        server = DevServer.serve(directory, 0);
        server.reportChangesTo(changed::addAll);
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private HttpResponse<byte[]> ask(String name, String... headers) throws Exception {
        HttpRequest.Builder asking = HttpRequest.newBuilder(URI.create(server.address() + name));
        if (headers.length > 0) {
            asking.headers(headers);
        }
        return browser.send(asking.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String nameOf(HttpResponse<byte[]> given) {
        return given.headers().firstValue("ETag").orElseThrow();
    }

    @Test
    @DisplayName("a browser that has the file is told it has not changed, with nothing sent, until it does change")
    void sendsNothingTwice() throws Exception {
        String had = nameOf(ask("main.reb"));

        HttpResponse<byte[]> again = ask("main.reb", "If-None-Match", had);
        assertThat(again.statusCode()).isEqualTo(304);
        assertThat(again.body()).isEmpty();
        assertThat(nameOf(again)).isEqualTo(had);

        Files.writeString(directory.resolve("main.reb"), "Rebol [title: {changed}]");
        HttpResponse<byte[]> changedSince = ask("main.reb", "If-None-Match", had);
        assertThat(changedSince.statusCode()).isEqualTo(200);
        assertThat(changedSince.body()).asString(StandardCharsets.UTF_8).isEqualTo("Rebol [title: {changed}]");
        assertThat(nameOf(changedSince)).isNotEqualTo(had);
    }

    @Test
    @DisplayName("one of several the browser has is enough, and another file's is not")
    void findsItAmongSeveral() throws Exception {
        String had = nameOf(ask("main.reb"));

        String another = nameOf(ask("other.reb"));

        assertThat(ask("main.reb", "If-None-Match", another + ", " + had).statusCode()).isEqualTo(304);
        assertThat(ask("main.reb", "If-None-Match", another).statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("a file the browser had already is watched, so saving it is a change")
    void watchesWhatWasNotSent() throws Exception {
        String had = nameOf(ask("main.reb"));
        server.beginRun();
        ask("main.reb", "If-None-Match", had);

        Files.writeString(directory.resolve("main.reb"), "Rebol [title: {saved}]");

        assertThat(changed.poll(30, TimeUnit.SECONDS)).isEqualTo("main.reb");
    }

    @ParameterizedTest
    @ValueSource(strings = {"main.reb", "program.wasm"})
    @DisplayName("a script and the program are compressed for a browser that reads gzip, and are the same when read")
    void compressesWhatGetsSmaller(String name) throws Exception {
        HttpResponse<byte[]> given = ask(name, "Accept-Encoding", "br, gzip");

        assertThat(given.headers().firstValue("Content-Encoding")).contains("gzip");
        assertThat(given.headers().firstValue("Vary")).contains("Accept-Encoding");
        assertThat(given.body().length).isLessThan(LONG_SCRIPT.length() / 10);
        assertThat(new GZIPInputStream(new ByteArrayInputStream(given.body())).readAllBytes())
                .asString(StandardCharsets.UTF_8).isEqualTo(LONG_SCRIPT);
    }

    @Test
    @DisplayName("nothing is compressed for an asker that does not say it reads gzip, and a picture never is")
    void leavesTheRestAsItIs() throws Exception {
        assertThat(ask("main.reb").headers().firstValue("Content-Encoding")).isEmpty();
        assertThat(ask("main.reb", "Accept-Encoding", "gzip;q=0").headers().firstValue("Content-Encoding")).isEmpty();
        HttpResponse<byte[]> picture = ask("photo.png", "Accept-Encoding", "gzip");
        assertThat(picture.headers().firstValue("Content-Encoding")).isEmpty();
        assertThat(picture.body()).asString(StandardCharsets.UTF_8).isEqualTo(LONG_SCRIPT);
    }

    @Test
    @DisplayName("what is refused is never kept")
    void refusalsAreNotKept() throws Exception {
        HttpResponse<byte[]> gone = ask("gone.reb");

        assertThat(gone.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(gone.headers().firstValue("ETag")).isEmpty();
    }
}
