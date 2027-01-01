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
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class APhoneIsGivenItsAppAsItIsNowEndToEndTest {

    private static final String LIST = "jebol-dev/files";

    @TempDir
    Path directory;

    private final HttpClient phone = HttpClient.newHttpClient();
    private final BlockingQueue<String> changed = new LinkedBlockingQueue<>();
    private DevServer server;

    @BeforeEach
    void serve() throws IOException {
        save("app/app.reb", "title: {Notes}");
        save("app/main.reb", "Rebol [] print {as it is now}");
        save("app/a photo.png", "photo");
        save("app/words.txt", "for every system");
        save("app/android/files/words.txt", "for Android");
        save("app/web/files/words.txt", "for the web");
        save("app/tests/help.reb", "Rebol []");
        save("app/.env", "PASSWORD=x");
        save("app/upload.jks", "a key");
        server = DevServer.servePhone(directory.resolve("app"), 0);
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
        return phone.send(HttpRequest.newBuilder(URI.create(server.address() + path)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String get(String path) throws Exception {
        HttpResponse<String> answered = ask(path);
        assertThat(answered.statusCode()).as(path).isEqualTo(200);
        return answered.body();
    }

    private static String checksum(String contents) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(contents.getBytes(StandardCharsets.UTF_8)));
    }

    private int port() {
        return URI.create(server.address()).getPort();
    }

    private String askAs(String host) throws IOException {
        try (Socket asking = new Socket(InetAddress.getLoopbackAddress(), port())) {
            asking.getOutputStream().write(("GET /main.reb HTTP/1.1\r\nHost: " + host
                    + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            asking.getOutputStream().flush();
            return new String(asking.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("the list has every file a package would carry and the app's tests, as a url writes it, each with its checksum")
    void listsTheApp() throws Exception {
        List<String> listed = get(LIST).lines().toList();

        assertThat(listed).containsExactly(
                checksum("photo") + " a%20photo.png",
                checksum("Rebol [] print {as it is now}") + " main.reb",
                checksum("Rebol []") + " tests/help.reb",
                checksum("for Android") + " words.txt");
    }

    @Test
    @DisplayName("each file is given as it is now, and Android's own copy of one in place of the app's")
    void givesTheAppAsItIs() throws Exception {
        assertThat(get("main.reb")).contains("as it is now");
        assertThat(get("a%20photo.png")).isEqualTo("photo");
        assertThat(get("words.txt")).isEqualTo("for Android");

        save("app/main.reb", "Rebol [] print {changed}");

        assertThat(get("main.reb")).contains("changed");
        assertThat(get(LIST)).contains(checksum("Rebol [] print {changed}") + " main.reb");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "app.reb", "app.json", "index.html", ".env", "upload.jks", "web/files/words.txt",
            "android/files/words.txt", "jebol-dev/reload.js", "jebol-dev/changes", "jebol-dev/"})
    @DisplayName("what a package would not carry is not there, and neither is anything of a page's")
    void keepsTheRestBack(String path) throws Exception {
        assertThat(ask(path).statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("a file the phone was given is watched, and so is one that joins the list")
    void watchesWhatItGave() throws Exception {
        get(LIST);

        save("app/main.reb", "Rebol [] print {changed}");
        assertThat(changed.take()).isEqualTo("main.reb");

        save("app/new.txt", "new");
        assertThat(changed.take()).isEqualTo("new.txt");
    }

    @Test
    @DisplayName("the port the phone knows it by is allowed once the server is told of it, and no other name or port is")
    void allowsThePhonesPort() throws Exception {
        int onPhone = port() == 41000 ? 41001 : 41000;
        assertThat(askAs("127.0.0.1:" + onPhone)).startsWith("HTTP/1.1 403");

        server.allowPhonesPort(onPhone);

        assertThat(askAs("127.0.0.1:" + onPhone)).startsWith("HTTP/1.1 200");
        assertThat(askAs("evil.test:" + onPhone)).startsWith("HTTP/1.1 403");
        assertThat(askAs("127.0.0.1:" + (onPhone + 2))).startsWith("HTTP/1.1 403");
        assertThat(askAs("127.0.0.1:" + port())).startsWith("HTTP/1.1 200");
    }
}
