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
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(60)
class TheDevServerAnswersThisMachineAloneEndToEndTest {

    @TempDir
    Path directory;

    private DevServer server;
    private int port;

    @BeforeEach
    void serve() throws IOException {
        Files.writeString(directory.resolve("main.reb"), "Rebol []");
        Files.writeString(directory.resolve("a photo.png"), "photo");
        Files.writeString(directory.resolve("empty.txt"), "");
        Files.writeString(directory.resolve(".env"), "PASSWORD=x");
        server = DevServer.serve(directory, 0);
        port = URI.create(server.address()).getPort();
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private String ask(String line, String host, String... headers) throws IOException {
        try (Socket asking = new Socket(InetAddress.getLoopbackAddress(), port)) {
            String request = line + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n"
                    + String.join("", List.of(headers).stream().map(each -> each + "\r\n").toList()) + "\r\n";
            asking.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            asking.getOutputStream().flush();
            return new String(asking.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private String here() {
        return "127.0.0.1:" + port;
    }

    @Test
    @DisplayName("a file is given as it is now, and a browser that keeps it asks again each time")
    void givesAFile() throws IOException {
        assertThat(ask("GET /main.reb", here())).startsWith("HTTP/1.1 200").endsWith("\r\n\r\nRebol []")
                .containsIgnoringCase("Cache-Control: no-cache");

        Files.writeString(directory.resolve("main.reb"), "Rebol [title: {now}]");

        assertThat(ask("GET /main.reb", "localhost:" + port)).endsWith("\r\n\r\nRebol [title: {now}]");
    }

    @Test
    @DisplayName("an empty file is given, and HEAD says how long a file is without giving it")
    void givesNothingWhereThereIsNothing() throws IOException {
        assertThat(ask("GET /empty.txt", here())).startsWith("HTTP/1.1 200").endsWith("\r\n\r\n");
        assertThat(ask("HEAD /main.reb", here())).startsWith("HTTP/1.1 200").endsWith("\r\n\r\n")
                .containsIgnoringCase("Content-Length: 8");
    }

    @Test
    @DisplayName("a name with a space in it is written in the url it prints")
    void writesAName() {
        assertThat(server.addressOf("a photo.png")).isEqualTo("http://127.0.0.1:" + port + "/a%20photo.png");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/gone.reb", "/.env", "/%2eenv", "/%2e%2e/main.reb", "/..%2fmain.reb", "/", "/main.reb%00"})
    @DisplayName("a file that is not there and one kept back are the same: there is no such file")
    void saysThereIsNoSuchFile(String path) throws IOException {
        assertThat(ask("GET " + path, here())).startsWith("HTTP/1.1 404").doesNotContain("PASSWORD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"evil.test", "evil.test:%d", "127.0.0.1", "127.0.0.1:1", "localhost.evil.test:%d", ""})
    @DisplayName("a request that reached this machine by another name is refused")
    void refusesAnotherName(String host) throws IOException {
        assertThat(ask("GET /main.reb", host.replace("%d", Integer.toString(port))))
                .startsWith("HTTP/1.1 403").doesNotContain("Rebol []");
    }

    @Test
    @DisplayName("a page of another site may not load a file, and this server's own page may")
    void refusesAnotherSitesPage() throws IOException {
        assertThat(ask("GET /main.reb", here(), "Sec-Fetch-Site: cross-site")).startsWith("HTTP/1.1 403");
        assertThat(ask("GET /main.reb", here(), "Sec-Fetch-Site: same-site")).startsWith("HTTP/1.1 403");
        assertThat(ask("GET /main.reb", here(), "Sec-Fetch-Site: same-origin")).startsWith("HTTP/1.1 200");
        assertThat(ask("GET /main.reb", here(), "Sec-Fetch-Site: none")).startsWith("HTTP/1.1 200");
    }

    @Test
    @DisplayName("nothing can be sent to it")
    void takesNothing() throws IOException {
        assertThat(ask("PUT /main.reb", here(), "Content-Length: 0")).startsWith("HTTP/1.1 405");
        assertThat(ask("DELETE /main.reb", here())).startsWith("HTTP/1.1 405");
        assertThat(Files.readString(directory.resolve("main.reb"))).isEqualTo("Rebol []");
    }

    @Test
    @DisplayName("nobody reaches it through this machine's address on a network")
    void listensToNoNetwork() throws IOException {
        List<InetAddress> onNetworks = NetworkInterface.networkInterfaces()
                .flatMap(NetworkInterface::inetAddresses)
                .filter(address -> !address.isLoopbackAddress() && !address.isLinkLocalAddress())
                .toList();

        for (InetAddress address : onNetworks) {
            assertThatThrownBy(() -> new Socket(address, port).close()).as(address.toString())
                    .isInstanceOf(SocketException.class);
        }
    }
}
