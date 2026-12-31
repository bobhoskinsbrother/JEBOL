package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class HttpdWithstandsAHostileClientTest {

    private static final Duration TIME_LIMIT = Duration.ofSeconds(100);
    private static final int LONGEST_SILENCE_IN_MILLISECONDS = 20_000;
    private static final int DRIP_INTERVAL_IN_MILLISECONDS = 50;
    private static final String PAGE = "<p>the page</p>";
    private static final String ASK_FOR_PAGE = "GET /page.html HTTP/1.1\r\nConnection: close\r\n\r\n";
    private static final String HANDSHAKE = "GET /socket HTTP/1.1\r\nHost: here.example\r\nUpgrade: websocket\r\n"
            + "Connection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n";
    private static final int TEXT_FRAME = 0x81;
    private static final int CLOSE_FRAME = 0x88;
    private static final int MASKED = 0x80;

    @TempDir
    Path outside;

    private Path root;
    private Interpreter interpreter;
    private int port;

    @BeforeEach
    void makeTheSite() throws IOException {
        root = Files.createDirectories(outside.resolve("site"));
        Files.write(root.resolve("page.html"), PAGE.getBytes(StandardCharsets.UTF_8));
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(outside))
                        .withNetwork(AnInterpreter.socket()),
                OutputPort.discard(),
                Bounds.standard()
                        .withTimeLimit(TIME_LIMIT)
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY));
    }

    @AfterEach
    void closeTheServer() {
        run("try [close server]");
    }

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private void serve(String settings) {
        port = Integer.parseInt(run(String.format("""
                import 'httpd
                system/options/log/httpd: 0
                server: serve-http/no-wait [port: 0 root: %%/site/ %s]
                query server/extra/subport 'local-port""", settings)));
    }

    private interface Conversation {

        String hold(Socket client) throws IOException;
    }

    private String talk(Conversation conversation) {
        CompletableFuture<String> held = CompletableFuture.supplyAsync(() -> {
            try (Socket client = new Socket()) {
                client.connect(new InetSocketAddress("127.0.0.1", port), LONGEST_SILENCE_IN_MILLISECONDS);
                client.setSoTimeout(LONGEST_SILENCE_IN_MILLISECONDS);
                return conversation.hold(client);
            } catch (IOException failed) {
                return "failed: " + failed;
            }
        });
        while (!held.isDone()) {
            run("wait [server server/extra/subport 0.1] server/scheme/check-clients server");
        }
        return held.join();
    }

    private static void send(Socket client, String text) throws IOException {
        client.getOutputStream().write(text.getBytes(StandardCharsets.ISO_8859_1));
        client.getOutputStream().flush();
    }

    private static String readToTheEnd(Socket client) throws IOException {
        ByteArrayOutputStream read = new ByteArrayOutputStream();
        InputStream in = client.getInputStream();
        byte[] room = new byte[4096];
        try {
            for (int arrived; (arrived = in.read(room)) > 0;) {
                read.write(room, 0, arrived);
            }
        } catch (SocketTimeoutException stillOpen) {
            return read.toString(StandardCharsets.ISO_8859_1.name()) + "<still open>";
        } catch (SocketException reset) {
            return read.toString(StandardCharsets.ISO_8859_1.name());
        }
        return read.toString(StandardCharsets.ISO_8859_1.name());
    }

    private String ask(String request) {
        return talk(client -> {
            send(client, request);
            return readToTheEnd(client);
        });
    }

    private static String readStatus(String answer) {
        String[] parts = answer.split(" ", 3);
        return parts.length < 2 ? answer : parts[1];
    }

    private String finishWritingToClosedPeer() {
        return run("""
                close peer
                problem: try [
                    foreach type [wrote read] [
                        peer/awake make event! compose [type: (to lit-word! type) port: peer]
                    ]
                    none
                ]
                either error? problem [form problem] ['ignored]""");
    }

    @Test
    @DisplayName("a client that leaves before the rest of its page is written does not end the server")
    void outlivesAClientThatLeaves() {
        serve("""
                 actor: [
                    on-header: func [ctx] [
                        foreach each server/state [if same? ctx each/extra [peer: each]]
                    ]
                ]""");
        ask(ASK_FOR_PAGE);
        run("peer/extra/out/content: {the rest}");

        assertThat(finishWritingToClosedPeer()).isEqualTo("ignored");
        assertStillServes();
    }

    private void assertStillServes() {
        assertThat(ask(ASK_FOR_PAGE)).startsWith("HTTP/1.1 200").endsWith(PAGE);
    }

    @Nested
    @DisplayName("the address it listens on")
    class TheAddress {

        @Test
        @DisplayName("is this machine's own, unless its settings say otherwise")
        void isThisMachinesOwn() {
            serve("");

            assertThat(run("query server/extra/subport 'local-ip")).isEqualTo("127.0.0.1");
            assertStillServes();
        }

        @Test
        @DisplayName("is every one when its settings ask for 0.0.0.0")
        void isEveryOneWhenAsked() {
            serve("listen: 0.0.0.0");

            assertThat(run("query server/extra/subport 'local-ip")).isEqualTo("0.0.0.0");
            assertStillServes();
        }

        @Test
        @DisplayName("is this machine's own when the scheme is opened by its url")
        void isThisMachinesOwnByUrl() {
            assertThat(run("""
                    import 'httpd
                    server: open httpd://:0
                    query server/extra/subport 'local-ip""")).isEqualTo("127.0.0.1");
        }
    }

    @Nested
    @DisplayName("a request's size")
    class TheSize {

        @Test
        @DisplayName("a header that never ends is refused with 431 and its connection closed")
        void refusesAnEndlessHeader() {
            serve("");
            char[] filling = new char[4096];
            Arrays.fill(filling, 'a');

            String answer = talk(client -> {
                try {
                    send(client, "GET /page.html HTTP/1.1\r\nX: ");
                    for (int sent = 0; sent < 256; sent++) {
                        send(client, new String(filling));
                    }
                } catch (SocketException closedByTheServer) {
                    return "closed";
                }
                return readToTheEnd(client);
            });

            assertThat(answer).satisfiesAnyOf(
                    refused -> assertThat(readStatus(refused)).isEqualTo("431"),
                    refused -> assertThat(refused).isEqualTo("closed"));
            assertThat(answer).doesNotContain("<still open>");
            assertStillServes();
        }

        @Test
        @DisplayName("the longest header is a setting, and one byte over it is refused")
        void holdsTheHeaderToItsSetting() {
            serve("max-header: 100");
            String start = "GET /page.html HTTP/1.1\r\nConnection: close\r\nX: ";
            String end = "\r\n\r\n";
            char[] filling = new char[100 - start.length() - end.length()];
            Arrays.fill(filling, 'a');

            assertThat(readStatus(ask(start + new String(filling) + end))).isEqualTo("200");
            assertThat(readStatus(ask(start + new String(filling) + "a" + end))).isEqualTo("431");
        }

        @Test
        @DisplayName("a body longer than the setting allows is refused with 413 before it is sent")
        void refusesALongBody() {
            serve("max-content: 10");

            assertThat(readStatus(ask("POST /page.html HTTP/1.1\r\nConnection: close\r\nContent-Length: 10\r\n\r\n0123456789")))
                    .isEqualTo("200");
            assertThat(ask("POST /page.html HTTP/1.1\r\nContent-Length: 11\r\n\r\n"))
                    .startsWith("HTTP/1.1 413").doesNotContain("<still open>");
        }
    }

    @Nested
    @DisplayName("where a request ends")
    class TheEnd {

        @ParameterizedTest(name = "a length of <{0}>")
        @DisplayName("is refused with 400 when its length is no whole number, negative, or given twice")
        @ValueSource(strings = {"-5", "4x", "+4", "4, 4", "4\r\nContent-Length: 5", "4\r\nContent-Length: 4", ""})
        void refusesAnUnsureLength(String length) {
            serve("");

            assertThat(ask("POST /page.html HTTP/1.1\r\nContent-Length: " + length + "\r\n\r\n0123"))
                    .startsWith("HTTP/1.1 400").doesNotContain("<still open>");
            assertStillServes();
        }

        @Test
        @DisplayName("is refused with 501 when it is chunked, which this server cannot read")
        void refusesChunks() {
            serve("");

            assertThat(ask("POST /page.html HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n"))
                    .startsWith("HTTP/1.1 501").doesNotContain("<still open>");
        }

        @Test
        @DisplayName("is refused with 400 when it is chunked and has a length, and what follows is not answered")
        void refusesBoth() {
            serve("");

            String answer = ask("POST /page.html HTTP/1.1\r\nContent-Length: 4\r\nTransfer-Encoding: chunked\r\n\r\n"
                    + "0\r\n\r\n" + ASK_FOR_PAGE);

            assertThat(answer).startsWith("HTTP/1.1 400").doesNotContain(PAGE).doesNotContain("<still open>");
        }
    }

    @Test
    @DisplayName("a client that sends a byte at a time is closed when its time is up, however often it writes")
    void closesASlowClient() {
        serve("header-time: 0:0:1");

        String ended = talk(client -> {
            client.setSoTimeout(DRIP_INTERVAL_IN_MILLISECONDS);
            for (int sent = 0; sent < LONGEST_SILENCE_IN_MILLISECONDS / DRIP_INTERVAL_IN_MILLISECONDS; sent++) {
                try {
                    send(client, "a");
                    if (client.getInputStream().read() < 0) {
                        return "closed";
                    }
                } catch (SocketTimeoutException nothingYet) {
                    continue;
                } catch (SocketException reset) {
                    return "closed";
                }
            }
            return "still open";
        });

        assertThat(ended).isEqualTo("closed");
        assertStillServes();
    }

    @Test
    @DisplayName("a server whose page says it is done stops, and returns what the page gave it")
    void stopsWhenDone() throws IOException {
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }
        CompletableFuture<String> page = CompletableFuture.supplyAsync(this::askUntilServed);

        assertThat(run(String.format("""
                import 'httpd
                system/options/log/httpd: 0
                serve-http [port: %d actor: [
                    On-Header: func [ctx [object!]] [
                        ctx/out/status: 200
                        ctx/out/content: {thank you}
                        ctx/done?: 'finished
                    ]
                ]]""", port))).isEqualTo("finished");
        assertThat(page.join()).endsWith("thank you");
    }

    private String askUntilServed() {
        while (true) {
            try (Socket client = new Socket("127.0.0.1", port)) {
                send(client, ASK_FOR_PAGE);
                return readToTheEnd(client);
            } catch (IOException notListeningYet) {
                Thread.onSpinWait();
            }
        }
    }

    @Nested
    @DisplayName("the files it serves")
    class TheFiles {

        @ParameterizedTest(name = "{0}")
        @DisplayName("stay inside its root, however the path is written")
        @ValueSource(strings = {"/../secret.txt", "/%2e%2e/secret.txt", "/..%2fsecret.txt", "/%252e%252e/secret.txt",
            "/..%5csecret.txt", "/..\\secret.txt", "/page.html/../../secret.txt", "//secret.txt", "/page.html%00.txt"})
        void stayInside(String path) throws IOException {
            Files.write(outside.resolve("secret.txt"), "secret".getBytes(StandardCharsets.UTF_8));
            serve("");

            assertThat(readStatus(ask("GET " + path + " HTTP/1.1\r\nConnection: close\r\n\r\n"))).isEqualTo("404");
        }

        @Test
        @DisplayName("do not include one reached through a link that leaves the root, while a link inside it works")
        @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC},
                because = "an ordinary user of Windows may not make a symbolic link")
        void excludeALinkOut() throws IOException {
            Files.write(outside.resolve("secret.txt"), "secret".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(root.resolve("out.txt"), Path.of("..", "secret.txt"));
            Files.createSymbolicLink(root.resolve("in.html"), Path.of("page.html"));
            serve("");

            assertThat(readStatus(ask("GET /out.txt HTTP/1.1\r\nConnection: close\r\n\r\n"))).isEqualTo("404");
            assertThat(ask("GET /in.html HTTP/1.1\r\nConnection: close\r\n\r\n")).endsWith(PAGE);
        }

        @Test
        @DisplayName("are listed with their names written as text, not as markup")
        void areListedAsText() throws IOException {
            Files.write(root.resolve("a&b 'c'.txt"), new byte[0]);
            serve("");

            assertThat(ask("GET / HTTP/1.1\r\nConnection: close\r\n\r\n"))
                    .contains("a&amp;b &#39;c&#39;.txt</a>")
                    .contains("""
                            <a href="a%26b%20%27c%27.txt">""")
                    .doesNotContain("a&b");
        }
    }

    @Test
    @DisplayName("what a client asks for is written in the access log with no control character, quote or space of its own")
    void keepsControlCharactersOutOfLog() throws IOException {
        serve("log-access: %/access.log");
        ask("GET /\u00C2\u009B31mred\u007F\" HTTP/1.1\r\nConnection: close\r\n\r\n");
        ask("GET /caf\u00C3\u00A9%0Aline HTTP/1.1\r\nConnection: close\r\n\r\n");

        String log = new String(Files.readAllBytes(outside.resolve("access.log")), StandardCharsets.UTF_8);

        assertThat(log.split("\n")).hasSize(2);
        assertThat(log).contains("\"GET /%C2%9B31mred%7F%22 HTTP/1.1\" 404")
                .contains("\"GET /caf%C3%A9%0Aline HTTP/1.1\" 404");
    }

    @Nested
    @DisplayName("a websocket")
    class AWebsocket {

        private void serveWebsocket(String settings) {
            serve(settings + """
                     actor: [
                        on-header: func [ctx][actor/ws-handshake ctx]
                        on-read-websocket: func [ctx final? opcode][
                            foreach each server/state [if same? ctx each/extra [peer: each]]
                            ctx/out/content: join "heard " to string! ctx/inp/content
                        ]
                    ]""");
        }

        private byte[] exchange(byte... frame) {
            StringBuilder heard = new StringBuilder();
            heard.append(talk(client -> {
                send(client, HANDSHAKE + "\r\n");
                String greeting = readHeader(client.getInputStream());
                assertThat(readStatus(greeting)).isEqualTo("101");
                client.getOutputStream().write(frame);
                client.getOutputStream().flush();
                byte[] first = new byte[256];
                int arrived = client.getInputStream().read(first);
                return arrived < 0 ? "" : new String(first, 0, arrived, StandardCharsets.ISO_8859_1);
            }));
            return heard.toString().getBytes(StandardCharsets.ISO_8859_1);
        }

        private String readHeader(InputStream in) throws IOException {
            StringBuilder header = new StringBuilder();
            for (int octet; header.indexOf("\r\n\r\n") < 0 && (octet = in.read()) >= 0;) {
                header.append((char) octet);
            }
            return header.toString();
        }

        @Test
        @DisplayName("answers a masked frame of an allowed length")
        void answersAMaskedFrame() {
            serveWebsocket("");

            assertThat(new String(exchange((byte) TEXT_FRAME, (byte) (MASKED | 2), (byte) 0, (byte) 0, (byte) 0,
                    (byte) 0, (byte) 'h', (byte) 'i'), StandardCharsets.ISO_8859_1)).endsWith("heard hi");
        }

        @Test
        @DisplayName("whose client leaves before it is told that its message was written does not end the server")
        void outlivesAClientThatLeaves() {
            serveWebsocket("");
            exchange((byte) TEXT_FRAME, (byte) (MASKED | 2), (byte) 0, (byte) 0, (byte) 0,
                    (byte) 0, (byte) 'h', (byte) 'i');

            assertThat(finishWritingToClosedPeer()).isEqualTo("ignored");
            assertThat(new String(exchange((byte) TEXT_FRAME, (byte) (MASKED | 2), (byte) 0, (byte) 0, (byte) 0,
                    (byte) 0, (byte) 'h', (byte) 'i'), StandardCharsets.ISO_8859_1)).endsWith("heard hi");
        }

        @Test
        @DisplayName("is closed with 1002 on a frame that is not masked, as RFC 6455 requires")
        void closesOnAnUnmaskedFrame() {
            serveWebsocket("");

            assertThat(exchange((byte) TEXT_FRAME, (byte) 2, (byte) 'h', (byte) 'i'))
                    .containsExactly(CLOSE_FRAME, 2, 1002 >> 8, 1002 & 0xFF);
        }

        @Test
        @DisplayName("is closed with 1009 on a frame that declares more than the setting allows")
        void closesOnALongFrame() {
            serveWebsocket("max-content: 100");

            assertThat(exchange((byte) TEXT_FRAME, (byte) (MASKED | 126), (byte) 0, (byte) 101))
                    .containsExactly(CLOSE_FRAME, 2, 1009 >> 8, 1009 & 0xFF);
        }

        @Test
        @DisplayName("is closed with 1009 on a length of 64 bits, which can be negative")
        void closesOnAnImpossibleLength() {
            serveWebsocket("");

            assertThat(exchange((byte) TEXT_FRAME, (byte) (MASKED | 127), (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
                    (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF))
                    .containsExactly(CLOSE_FRAME, 2, 1009 >> 8, 1009 & 0xFF);
        }

        @Test
        @DisplayName("is refused with 403 to a page of another site, and opened to its own")
        void refusesAnotherSite() {
            serveWebsocket("");

            assertThat(ask(HANDSHAKE + "Origin: https://elsewhere.example\r\n\r\n")).startsWith("HTTP/1.1 403");
            assertThat(talk(client -> {
                send(client, HANDSHAKE + "Origin: http://here.example\r\n\r\n");
                return readHeader(client.getInputStream());
            })).startsWith("HTTP/1.1 101");
        }
    }
}
