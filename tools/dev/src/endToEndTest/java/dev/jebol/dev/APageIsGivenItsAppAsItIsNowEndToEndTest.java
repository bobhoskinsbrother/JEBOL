package dev.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class APageIsGivenItsAppAsItIsNowEndToEndTest {

    private static final Pattern START = Pattern.compile("data-start=\"([^\"]+)\"");

    @TempDir
    Path directory;

    private final HttpClient browser = HttpClient.newHttpClient();
    private final BlockingQueue<String> changed = new LinkedBlockingQueue<>();
    private DevServer server;

    @BeforeEach
    void serve() throws IOException {
        save("app/app.reb", "title: {Notes}");
        save("app/main.reb", "Rebol [] print {as it is now}");
        save("app/lib/part.reb", "Rebol []");
        save("site/index.html", "<!doctype html>\n<html><head><title>Notes</title></head><body></body></html>\n");
        save("site/jebol-web.wasm", "the program");
        save("site/icons/icon-192.png", "an icon");
        save("site/main.reb", "Rebol [] print {as it was packaged}");
        save("site/gone.txt", "as it was packaged");
        save("site/app.json", """
                {"files":["gone.txt","main.reb"],"colour":"0.120.215","look":"material",\
                "requires":["brotli"],"entry":"main.reb"}""");
        server = DevServer.servePage(directory.resolve("app"), directory.resolve("site"), 0);
        server.reportChangesTo(changed::addAll);
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private void save(String name, String contents) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private HttpResponse<String> ask(String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(URI.create(server.address() + path)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String get(String path) throws Exception {
        HttpResponse<String> answered = ask(path);
        assertThat(answered.statusCode()).as(path).isEqualTo(200);
        return answered.body();
    }

    private String startOf(String page) {
        Matcher found = START.matcher(page);
        assertThat(found.find()).as(page).isTrue();
        return found.group(1);
    }

    @Test
    @DisplayName("the app's files come from its folder, as they are now, and never from the site's copies of them")
    void givesTheAppAsItIs() throws Exception {
        assertThat(get("main.reb")).contains("as it is now");
        save("app/main.reb", "Rebol [] print {and now}");
        assertThat(get("main.reb")).contains("and now");

        assertThat(ask("gone.txt").statusCode()).isEqualTo(404);
        assertThat(ask("app.reb").statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("the page, the program and the icons come from the site")
    void givesTheSitesOwn() throws Exception {
        save("app/index.html", "the app's own");

        assertThat(get("")).contains("<title>Notes</title>");
        assertThat(get("index.html")).contains("<title>Notes</title>");
        assertThat(get("jebol-web.wasm")).isEqualTo("the program");
        assertThat(get("icons/icon-192.png")).isEqualTo("an icon");
        assertThat(ask("").headers().firstValue("Content-Type")).contains("text/html; charset=utf-8");
        assertThat(get("app.json")).doesNotContain("index.html");
    }

    @Test
    @DisplayName("the list of files is what a package would carry now, and the rest of what the site declares is kept")
    void listsWhatIsThere() throws Exception {
        save("app/pictures/a dot.png", "a dot");
        save("app/build/made.txt", "made");
        save("app/android/files/main.reb", "Rebol []");
        save("app/upload.jks", "a key");
        save("app/lib/.env", "PASSWORD=x");
        save("app/main.reb~", "Rebol [] print {before}");
        save("app/#main.reb#", "Rebol [] print {not saved yet}");

        assertThat(get("app.json")).isEqualTo("""
                {"files":["lib/part.reb","main.reb","pictures/a dot.png"],"colour":"0.120.215","look":"material",\
                "requires":["brotli"],"entry":"main.reb"}""");
        assertThat(get("pictures/a%20dot.png")).isEqualTo("a dot");
        for (String kept : List.of("build/made.txt", "android/files/main.reb", "upload.jks", "lib/.env", "main.reb~")) {
            assertThat(ask(kept).statusCode()).as(kept).isEqualTo(404);
        }
    }

    @Test
    @DisplayName("the app's tests and what they share are given too, though no package carries them, and saving one is no change")
    void givesTheTests() throws Exception {
        save("app/tests/helpers/help.reb", "Rebol [] helped: {yes}");
        save("app/tests/.env", "PASSWORD=x");

        assertThat(get("app.json")).contains("""
                "files":["lib/part.reb","main.reb"]""", """
                "tests":["tests/helpers/help.reb"]""");
        assertThat(get("tests/helpers/help.reb")).contains("helped");
        assertThat(ask("tests/.env").statusCode()).isEqualTo(404);

        get("main.reb");
        save("app/tests/helpers/help.reb", "Rebol [] helped: {again}");
        save("app/tests/first.reb", "Rebol []");
        save("app/main.reb", "Rebol [] print {after}");
        assertThat(changed.take()).isEqualTo("main.reb");
        assertThat(changed).isEmpty();
        assertThat(get("tests/helpers/help.reb")).contains("again");
    }

    @Test
    @DisplayName("the web's own copy of a file is given in place of the app's, by the app's name for it")
    void givesTheWebsOwn() throws Exception {
        save("app/web/files/main.reb", "Rebol [] print {on the web}");
        save("app/web/files/only.txt", "only on the web");
        save("app/web/index.html", "the page's template");

        assertThat(get("main.reb")).contains("on the web");
        assertThat(get("app.json")).contains("""
                "files":["lib/part.reb","main.reb","only.txt"]""");
        assertThat(ask("web/files/main.reb").statusCode()).isEqualTo(404);
        save("app/web/files/main.reb", "Rebol [] print {on the web, and now}");
        assertThat(changed.take()).isEqualTo("web/files/main.reb");
    }

    @Test
    @DisplayName("a file added to the folder is a change, in a new folder too, and one that has gone is none")
    void reportsWhatIsAdded() throws Exception {
        get("app.json");
        get("main.reb");
        get("lib/part.reb");

        save("app/words/new.txt", "new");
        assertThat(changed.take()).isEqualTo("words/new.txt");
        Files.delete(directory.resolve("app/lib/part.reb"));
        save("app/main.reb~", "Rebol [] print {before}");
        save("app/build/made.txt", "made");
        save("app/main.reb", "Rebol [] print {after}");
        assertThat(changed.take()).isEqualTo("main.reb");
        assertThat(changed).isEmpty();
        assertThat(get("app.json")).contains("""
                "files":["main.reb","words/new.txt"]""");
    }

    @Test
    @DisplayName("a file that changes while a page is still being given its files is a change")
    void reportsAChangeAnotherPageWasGiven() throws Exception {
        get("main.reb");
        save("app/main.reb", "Rebol [] print {after}");
        get("main.reb");

        assertThat(changed.take()).isEqualTo("main.reb");
    }

    @Test
    @DisplayName("the page listens for changes with a script the site has not got, and hears of one since it was given")
    void tellsThePage() throws Exception {
        String page = get("");
        assertThat(page).startsWith("<!doctype html>").contains("src=\"jebol-dev/reload.js\"");
        assertThat(get("jebol-dev/reload.js")).contains("EventSource");
        assertThat(directory.resolve("site/index.html")).content().doesNotContain("jebol-dev");

        server.startPagesAgain();

        HttpResponse<String> heard = ask("jebol-dev/changes?start=" + startOf(page));
        assertThat(heard.headers().firstValue("Content-Type")).contains("text/event-stream");
        assertThat(heard.body()).endsWith("event: start-again\ndata: changed\n\n");
        assertThat(startOf(get(""))).isNotEqualTo(startOf(page));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "app.json", "main.reb", "jebol-dev/changes?start=none", "jebol-dev/reload.js"})
    @DisplayName("another site's page is given nothing, and is told of no change")
    void refusesAnotherSite(String path) throws Exception {
        HttpRequest fromElsewhere = HttpRequest.newBuilder(URI.create(server.address() + path))
                .header("Sec-Fetch-Site", "cross-site").build();

        assertThat(browser.send(fromElsewhere, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);
    }
}
