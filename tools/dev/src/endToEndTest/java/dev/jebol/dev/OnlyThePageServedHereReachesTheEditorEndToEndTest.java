package dev.jebol.dev;

import dev.jebol.debug.Debugger;
import dev.jebol.debug.dap.RunElsewhere;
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
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class OnlyThePageServedHereReachesTheEditorEndToEndTest {

    private static final String FOLDER = "/home/a person/50% & \"more\"";
    private static final Pattern PAGE =
            Pattern.compile("data-page=\"([0-9a-f-]+)\" data-folder=\"([^\"<>&]+)\"");
    private static final String EVENT = """
            {"type":"event","event":"output","body":{}}""";

    @TempDir
    Path directory;

    private final HttpClient browser = HttpClient.newHttpClient();
    private DevServer server;

    @BeforeEach
    void serve() throws IOException {
        Path app = Files.createDirectories(directory.resolve("app"));
        Path site = Files.createDirectories(directory.resolve("site"));
        Files.writeString(app.resolve("main.reb"), "Rebol []");
        Files.writeString(site.resolve("index.html"), "<!doctype html>\n<html><head></head><body></body></html>\n");
        Files.writeString(site.resolve("app.json"), """
                {"files":["main.reb"],"requires":[],"entry":"main.reb"}""");
        FilesOnThisMachine files = new FilesOnThisMachine(url -> Optional.empty());
        EditorsPages pages = new EditorsPages(new RunElsewhere(new Debugger(files)), List.of(FOLDER));
        server = DevServer.servePage(app, site, Optional.of(pages), 0);
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private Matcher openPage() throws Exception {
        String page = browser.send(ask(""), HttpResponse.BodyHandlers.ofString()).body();
        Matcher found = PAGE.matcher(page);
        assertThat(found.find()).as(page).isTrue();
        return found;
    }

    private HttpRequest ask(String path, String... headers) {
        HttpRequest.Builder asked = HttpRequest.newBuilder(URI.create(server.address() + path));
        return (headers.length > 0 ? asked.headers(headers) : asked).build();
    }

    private int post(String path, String said, String... headers) throws Exception {
        HttpRequest.Builder asked = HttpRequest.newBuilder(URI.create(server.address() + path))
                .POST(HttpRequest.BodyPublishers.ofString(said));
        return browser.send((headers.length > 0 ? asked.headers(headers) : asked).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private BufferedReader listen(String page) throws Exception {
        HttpResponse<InputStream> stream = browser.send(ask("jebol-dev/editor?page=" + page),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(stream.statusCode()).isEqualTo(200);
        BufferedReader events = new BufferedReader(new InputStreamReader(stream.body(), StandardCharsets.UTF_8));
        String line = events.readLine();
        while (!line.equals("event: begin")) {
            line = events.readLine();
        }
        return events;
    }

    @Test
    @DisplayName("each page is given a name of its own, and its app's folder, whatever is in the folder's name")
    void namesEachPage() throws Exception {
        Matcher first = openPage();
        Matcher second = openPage();

        assertThat(first.group(1)).isNotEqualTo(second.group(1));
        assertThat(URLDecoder.decode(first.group(2), StandardCharsets.UTF_8)).isEqualTo(FOLDER);
        assertThat(first.group(2)).doesNotContain("+");
        assertThat(browser.send(ask("jebol-dev/editor.js"), HttpResponse.BodyHandlers.ofString()).body())
                .contains("jebolEditor");
    }

    @Test
    @DisplayName("a page is connected once, by the name it was given, and is heard until it says that it goes")
    void hearsItsOwnPage() throws Exception {
        String page = openPage().group(1);
        assertThat(post("jebol-dev/editor?page=" + page, EVENT)).isEqualTo(404);

        try (BufferedReader events = listen(page)) {
            assertThat(events.readLine()).isEqualTo("data: ready");
            assertThat(post("jebol-dev/editor?page=" + page, EVENT)).isEqualTo(204);
            assertThat(browser.send(ask("jebol-dev/editor?page=" + page), HttpResponse.BodyHandlers.discarding())
                    .statusCode()).isEqualTo(404);

            assertThat(post("jebol-dev/editor?page=" + page, "")).isEqualTo(204);
            assertThat(post("jebol-dev/editor?page=" + page, EVENT)).isEqualTo(404);
        }
    }

    @Test
    @DisplayName("a page is written to while nothing is said, so that one that has gone is found")
    void writesToAQuietPage() throws Exception {
        try (BufferedReader events = listen(openPage().group(1))) {
            assertThat(events.readLine()).isEqualTo("data: ready");
            assertThat(events.readLine()).isEmpty();
            assertThat(events.readLine()).isEqualTo(":");
            assertThat(events.readLine()).isEmpty();
            assertThat(events.readLine()).isEqualTo(":");
        }
    }

    @Test
    @DisplayName("a page this server did not give, and another site's, are neither told nor heard")
    void refusesStrangers() throws Exception {
        assertThat(post("jebol-dev/editor?page=guessed", EVENT)).isEqualTo(404);
        assertThat(post("jebol-dev/editor", EVENT)).isEqualTo(404);
        assertThat(browser.send(ask("jebol-dev/editor?page=guessed"), HttpResponse.BodyHandlers.discarding())
                .statusCode()).isEqualTo(404);

        String page = openPage().group(1);
        assertThat(browser.send(ask("jebol-dev/editor?page=" + page, "Sec-Fetch-Site", "cross-site"),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);
        assertThat(post("jebol-dev/editor?page=" + page, EVENT, "Sec-Fetch-Site", "cross-site")).isEqualTo(403);
        assertThat(post("main.reb", "Rebol [] print 1")).isEqualTo(405);
    }

    @Test
    @DisplayName("a page served with no port asked for has no debugger's script and takes no message")
    void hasNoneUnasked() throws Exception {
        try (DevServer plain = DevServer.servePage(directory.resolve("app"), directory.resolve("site"), 0)) {
            String page = browser.send(HttpRequest.newBuilder(URI.create(plain.address())).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            assertThat(page).contains("reload.js").doesNotContain("editor.js");
            assertThat(browser.send(HttpRequest.newBuilder(URI.create(plain.address() + "jebol-dev/editor"))
                    .POST(HttpRequest.BodyPublishers.ofString(EVENT)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(405);
        }
    }
}
