package dev.jebol.dev;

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
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAppInTheSimulatorIsGivenItsFilesAndToldOfChangesEndToEndTest {

    private static final String LISTENING = ": listening";

    @TempDir
    Path directory;

    private final HttpClient app = HttpClient.newHttpClient();
    private DevServer server;

    @BeforeEach
    void serve() throws IOException {
        save("app.reb", "title: {Notes}");
        save("main.reb", "Rebol []");
        save("words.txt", "for every system");
        save("ios/files/words.txt", "for iOS");
        save("android/files/words.txt", "for Android");
        server = DevServer.serveSimulator(directory, 0);
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private void save(String name, String contents) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }

    private <T> T get(String path, HttpResponse.BodyHandler<T> as) throws Exception {
        HttpResponse<T> answered = app.send(HttpRequest.newBuilder(URI.create(server.address() + path)).build(), as);
        assertThat(answered.statusCode()).as(path).isEqualTo(200);
        return answered.body();
    }

    private String get(String path) throws Exception {
        return get(path, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private BufferedReader listen(String start) throws Exception {
        InputStream told = get("jebol-dev/changes?start=" + start, HttpResponse.BodyHandlers.ofInputStream());
        BufferedReader heard = new BufferedReader(new InputStreamReader(told, StandardCharsets.UTF_8));
        assertThat(heard.readLine()).isEqualTo(LISTENING);
        assertThat(heard.readLine()).isEmpty();
        return heard;
    }

    @Test
    @DisplayName("the files are listed as for a phone, with iOS's own copy of one in place of the app's")
    void givesIossOwn() throws Exception {
        assertThat(get("jebol-dev/files").lines()).hasSize(2)
                .anyMatch(line -> line.endsWith(" main.reb")).anyMatch(line -> line.endsWith(" words.txt"));
        assertThat(get("words.txt")).isEqualTo("for iOS");
    }

    @Test
    @DisplayName("an app that listens is told of a problem line by line, and then to start again")
    void tellsTheAppThatListens() throws Exception {
        try (BufferedReader heard = listen(get("jebol-dev/start"))) {
            server.showProblem("main.reb does not load:\n** near: [");
            assertThat(heard.readLine()).isEqualTo("event: problem");
            assertThat(heard.readLine()).isEqualTo("data: main.reb does not load:");
            assertThat(heard.readLine()).isEqualTo("data: ** near: [");
            assertThat(heard.readLine()).isEmpty();

            server.startPagesAgain();
            assertThat(heard.readLine()).isEqualTo("event: start-again");
        }
    }

    @Test
    @DisplayName("an app whose files were listed before a change is told to start again as soon as it listens")
    void tellsTheAppThatWasFetching() throws Exception {
        String start = get("jebol-dev/start");
        server.startPagesAgain();

        try (BufferedReader heard = listen(start)) {
            assertThat(heard.readLine()).isEqualTo("event: start-again");
        }
        assertThat(get("jebol-dev/start")).isNotEqualTo(start);
    }
}
