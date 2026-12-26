package dev.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class WholeConnectionTlsTest {

    private final List<List<byte[]>> judged = new ArrayList<>();
    private final WholeConnectionTls transport = new WholeConnectionTls();

    private ServerCheck answering(Optional<CertificateMistrust> answer) {
        return chain -> {
            judged.add(chain);
            return answer;
        };
    }

    private SecureSession startTrusting(String host, int port) {
        return transport.startClient(host, port, answering(Optional.empty()));
    }

    private static byte[] octets(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    @Nested
    @DisplayName("a session whose connection the host opened with TLS")
    class AClaimedSession {

        @Test
        @DisplayName("opens at its beginning with nothing to send, the host having shaken hands already")
        void opensAtTheBeginning() {
            SecureSession session = startTrusting("example.test", 443);
            transport.claimClient(443).orElseThrow().judge(List.of(octets("leaf")));

            SecureSession.Exchange begun = session.begin();

            assertThat(begun.state()).isEqualTo(SecureSession.State.OPEN);
            assertThat(begun.toNetwork()).isEmpty();
            assertThat(begun.arrived()).isEmpty();
            assertThat(begun.failure()).isEmpty();
        }

        @Test
        @DisplayName("hands what arrives to the script untouched")
        void passesWhatArrives() {
            SecureSession session = startTrusting("example.test", 443);
            transport.claimClient(443).orElseThrow();
            session.begin();

            SecureSession.Exchange received = session.receive(octets("HTTP/1.1 200 OK"));

            assertThat(received.arrived()).isEqualTo(octets("HTTP/1.1 200 OK"));
            assertThat(received.toNetwork()).isEmpty();
            assertThat(received.state()).isEqualTo(SecureSession.State.OPEN);
        }

        @Test
        @DisplayName("hands what the script sends to the network untouched")
        void passesWhatIsSent() {
            SecureSession session = startTrusting("example.test", 443);
            transport.claimClient(443).orElseThrow();
            session.begin();

            SecureSession.Exchange sent = session.send(octets("GET / HTTP/1.0"));

            assertThat(sent.toNetwork()).isEqualTo(octets("GET / HTTP/1.0"));
            assertThat(sent.arrived()).isEmpty();
        }

        @Test
        @DisplayName("closes with nothing to send, the host ending TLS when it closes the connection")
        void closes() {
            SecureSession session = startTrusting("example.test", 443);
            transport.claimClient(443).orElseThrow();
            session.begin();

            SecureSession.Exchange closed = session.close();

            assertThat(closed.state()).isEqualTo(SecureSession.State.CLOSED);
            assertThat(closed.toNetwork()).isEmpty();
            assertThat(closed.failure()).isEmpty();
        }

        @Test
        @DisplayName("tells the host the name it asked for, which the host sends as the server's name")
        void namesItsHost() {
            startTrusting("example.test", 443);

            assertThat(transport.claimClient(443).orElseThrow().hostName()).isEqualTo("example.test");
        }
    }

    @Nested
    @DisplayName("the server's chain, judged as the host shakes hands")
    class TheJudgement {

        @Test
        @DisplayName("goes to the session's own check, and a trusted chain lets the handshake go on")
        void trusted() {
            startTrusting("example.test", 443);
            List<byte[]> chain = List.of(octets("leaf"), octets("intermediate"));

            boolean goesOn = transport.claimClient(443).orElseThrow().judge(chain);

            assertThat(goesOn).isTrue();
            assertThat(judged).containsExactly(chain);
        }

        @Test
        @DisplayName("ends the session at its beginning with the check's reason, as on a host that runs TLS itself")
        void mistrusted() {
            SecureSession session = transport.startClient("example.test", 443,
                    answering(Optional.of(CertificateMistrust.WRONG_HOST)));
            boolean goesOn = transport.claimClient(443).orElseThrow().judge(List.of(octets("leaf")));

            SecureSession.Exchange begun = session.begin();

            assertThat(goesOn).isFalse();
            assertThat(begun.state()).isEqualTo(SecureSession.State.CLOSED);
            assertThat(begun.failure()).contains(new SecureSession.Failure.Mistrusted(CertificateMistrust.WRONG_HOST));
        }

        @Test
        @DisplayName("ends the session at its beginning with the host's reason when the handshake fails otherwise")
        void handshakeFails() {
            SecureSession session = startTrusting("example.test", 443);
            transport.claimClient(443).orElseThrow().reportHandshakeFailure("the server offered no common protocol");

            assertThat(session.begin().failure())
                    .contains(new SecureSession.Failure.Refused("the server offered no common protocol"));
        }
    }

    @Nested
    @DisplayName("a connection that was open before its session began")
    class AnUpgrade {

        @Test
        @DisplayName("is refused at the session's beginning, since this host opens TLS only on a new connection")
        void refused() {
            SecureSession session = startTrusting("mail.example.test", 587);

            SecureSession.Exchange begun = session.begin();

            assertThat(begun.state()).isEqualTo(SecureSession.State.CLOSED);
            assertThat(begun.failure()).contains(new SecureSession.Failure.Refused(
                    "this host opens TLS only on a new connection, so it cannot upgrade one already open"));
        }

        @Test
        @DisplayName("leaves no session behind for the next connection to that port to claim")
        void leavesNothing() {
            startTrusting("mail.example.test", 587).begin();

            assertThat(transport.claimClient(587)).isEmpty();
        }
    }

    @Nested
    @DisplayName("a server, whose listener the host opens with TLS")
    class AServer {

        private final RsaServerKey key = new RsaServerKey(new byte[] {1}, new byte[] {3}, new byte[] {5},
                new byte[] {7}, new byte[] {11});
        private final List<byte[]> chain = List.of(octets("leaf"), octets("intermediate"));

        @Test
        @DisplayName("hands its certificates and key to the listener opened next on its port")
        void handsItsIdentityToTheListener() {
            transport.prepareServer(8443, chain, key);

            WholeConnectionTls.ServerIdentity identity = transport.claimServer(8443).orElseThrow();

            assertThat(identity.certificateChain()).containsExactlyElementsOf(chain);
            assertThat(identity.key()).isSameAs(key);
        }

        @Test
        @DisplayName("hands them over once, and a listener on another port opens without TLS")
        void once() {
            transport.prepareServer(8443, chain, key);

            assertThat(transport.claimServer(8080)).isEmpty();
            assertThat(transport.claimServer(8443)).isPresent();
            assertThat(transport.claimServer(8443)).isEmpty();
        }

        @Test
        @DisplayName("passes what each client sends to the script, and what the script answers to the client")
        void passesBytesThrough() {
            SecureSession session = transport.startServer(chain, key);

            assertThat(session.begin().state()).isEqualTo(SecureSession.State.OPEN);
            assertThat(session.receive(octets("GET /")).arrived()).isEqualTo(octets("GET /"));
            assertThat(session.send(octets("200 OK")).toNetwork()).isEqualTo(octets("200 OK"));
            assertThat(session.close().state()).isEqualTo(SecureSession.State.CLOSED);
        }
    }

    @Nested
    @DisplayName("which connection claims a session")
    class TheClaim {

        @Test
        @DisplayName("a connection to a port no session asked for claims none, and opens without TLS")
        void noSession() {
            startTrusting("example.test", 443);

            assertThat(transport.claimClient(80)).isEmpty();
        }

        @Test
        @DisplayName("each session is claimed once, in the order the sessions started")
        void onceInOrder() {
            startTrusting("first.test", 443);
            startTrusting("second.test", 443);

            assertThat(transport.claimClient(443).map(WholeConnectionTls.Opening::hostName)).contains("first.test");
            assertThat(transport.claimClient(443).map(WholeConnectionTls.Opening::hostName)).contains("second.test");
            assertThat(transport.claimClient(443)).isEmpty();
        }

        @Test
        @DisplayName("a session closed before any connection claimed it is forgotten")
        void closedBeforeClaimed() {
            startTrusting("example.test", 443).close();

            assertThat(transport.claimClient(443)).isEmpty();
        }
    }
}
