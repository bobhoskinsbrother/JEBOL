package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class APathIsSentAsItsUrlWritesItTest {

    private static final String FINE = "HTTP/1.1 200 OK\r\nContent-Length: 4\r\n\r\nfine";

    private final ACannedPeer peer = new ACannedPeer();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(peer),
            OutputPort.discard(),
            Bounds.standard()
                    .withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK)
                    .grant(HostService.CLOCK));

    private void run(String source) {
        interpreter.defineNewWordsIn(source);
        assertThat(interpreter.display(interpreter.run(source))).doesNotStartWith("** ");
    }

    private String requestLine(int number) {
        List<String> sent = peer.whatItWasSent();
        return sent.get(number - 1).substring(0, sent.get(number - 1).indexOf("\r\n"));
    }

    private static String redirectTo(String location, String connection) {
        return "HTTP/1.1 302 Found\r\nLocation: " + location
                + "\r\nContent-Length: 0\r\nConnection: " + connection + "\r\n\r\n";
    }

    @Nested
    @DisplayName("a url read over http")
    class AUrl {

        @ParameterizedTest
        @ValueSource(strings = {"/a%20b", "/my%20files/a%20b.txt", "/a%3Fb=1", "/a%23b", "/a%2Fb", "/a%2Fb/c", "/a%25b",
                "/a+b", "/a%2Bb", "/%C3%A9/x", "/a%3fb", "/", "/dir/", "/dir%3F/", "/a?x=a%20b", "/a%3Fb?c=d%26e",
                "/a%3Bv=1:3@4!", "/..%2Fx"})
        @DisplayName("is asked for as it is written")
        void keepsWhatIsWritten(String path) {
            peer.willReply(FINE);
            run("read http://one.example" + path);
            assertThat(requestLine(1)).isEqualTo("GET " + path + " HTTP/1.1");
        }

        @ParameterizedTest
        @CsvSource({"é/ü, /%C3%A9/%C3%BC", "a b, /a%20b", "a%, /a%25", "50% off, /50%25%20off",
                "a;b, /a;b", "a^M^/X-Added: yes, /a%0D%0AX-Added:%20yes", "'', /"})
        @DisplayName("has what a url cannot hold escaped for it")
        void escapesTheRest(String name, String sent) {
            peer.willReply(FINE);
            run("read to url! {http://one.example/" + name + "}");
            assertThat(requestLine(1)).isEqualTo("GET " + sent + " HTTP/1.1");
        }

        @Test
        @DisplayName("with no path asks for /, with its query and without its fragment")
        void asksForRoot() {
            peer.willReply(FINE).willReply(FINE);
            run("read http://one.example?q=1");
            run("read http://one.example/a%20b#part");
            assertThat(requestLine(1)).isEqualTo("GET /?q=1 HTTP/1.1");
            assertThat(requestLine(2)).isEqualTo("GET /a%20b HTTP/1.1");
        }

        @Test
        @DisplayName("keeps its path with a user and a password before the host")
        void keepsPathAfterSignIn() {
            peer.willReply(FINE);
            run("read http://ann:p%2Fw%3F@one.example/a%3Fb");
            assertThat(requestLine(1)).isEqualTo("GET /a%3Fb HTTP/1.1");
        }

        @Test
        @DisplayName("a name escaped into it stays one name")
        void keepsNameWhole() {
            peer.willReply(FINE);
            run("read join http://one.example/files/ enhex {what? #1 50% a&b}");
            assertThat(requestLine(1)).isEqualTo("GET /files/what%3F%20%231%2050%25%20a%26b HTTP/1.1");
        }
    }

    @Nested
    @DisplayName("a port's own path")
    class ASpec {

        @Test
        @DisplayName("given in a block is escaped, a space as %20, and a ? in it starts a query as in R3")
        void escapesBlocksPath() {
            peer.willReply(FINE).willReply(FINE);
            run("read [scheme: 'http host: {one.example} path: %/a%20b?c=1]");
            run("read [scheme: 'http host: {one.example} path: {/a/b c}]");
            assertThat(requestLine(1)).isEqualTo("GET /a%20b?c=1 HTTP/1.1");
            assertThat(requestLine(2)).isEqualTo("GET /a/b%20c HTTP/1.1");
        }

        @Test
        @DisplayName("set after the port was made is the one asked for")
        void usesPathSetLater() {
            peer.willReply(FINE);
            run("""
                    p: make port! http://one.example/a/b
                    p/spec/path: %/c%20d/
                    read p""");
            assertThat(requestLine(1)).isEqualTo("GET /c%20d/b HTTP/1.1");
        }
    }

    @Nested
    @DisplayName("where a redirect points")
    class ARedirect {

        @ParameterizedTest
        @CsvSource({
                "http://two.example/a%20b%3Fc?d=%26, close",
                "http://one.example/a%20b%3Fc?d=%26, keep-alive",
                "/a%20b%3Fc?d=%26, close",
                "/a%20b%3Fc?d=%26, keep-alive",
        })
        @DisplayName("is asked for as the server wrote it")
        void keepsWhatIsWritten(String location, String connection) {
            peer.willReply(redirectTo(location, connection)).willReply(FINE);
            run("read http://one.example/start");
            assertThat(requestLine(2)).isEqualTo("GET /a%20b%3Fc?d=%26 HTTP/1.1");
        }
    }
}
