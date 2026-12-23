package org.jebol.application;

import org.jebol.adapter.host.JavaCertificateAuthority;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tls.LocalTlsServer.Identity;
import org.jebol.tls.ServerOfOneReply;
import org.jebol.tls.ServerOfOneReply.Ending;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AReplyOverHttpsIsWholeTest {

    private static final Instant FIXTURE_TIME = Instant.parse("2030-06-01T12:00:00Z");
    private static final String NO_LENGTH = "HTTP/1.1 200 OK\r\nConnection: close\r\n\r\nthe reply so far";
    private static final String MORE_DECLARED = "HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nthe reply so far";
    private static final String WHOLE = "HTTP/1.1 200 OK\r\nContent-Length: 16\r\n\r\nthe reply so far";
    private static final String NO_LAST_CHUNK =
            "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n10\r\nthe reply so far\r\n";

    private final TestCertificates fixtures = new TestCertificates();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts()
                    .withNetwork(AnInterpreter.socket())
                    .withCertificateAuthority(new JavaCertificateAuthority(
                            fixtures.trustOnly("test-root"), Clock.fixed(FIXTURE_TIME, ZoneOffset.UTC))),
            OutputPort.discard(),
            Bounds.standard()
                    .withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK)
                    .grant(HostService.WEB)
                    .grant(HostService.CLOCK)
                    .grant(HostService.CERTIFICATES));

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String read(String reply, Ending ending) throws IOException {
        Identity localhost = new Identity(fixtures.chain("localhost-rsa", "test-intermediate"),
                fixtures.readTheKey("localhost-rsa-key", "RSA"));
        try (ServerOfOneReply server = new ServerOfOneReply(localhost, reply, ending)) {
            return run("got: try [to string! read https://localhost:" + server.port()
                    + "/] either error? got [join {refused: } got/arg1][got]");
        }
    }

    @Test
    @DisplayName("one of no declared length ends when the server ends the session, without waiting for the connection to close")
    void endsWithTheSession() throws IOException {
        assertThat(read(NO_LENGTH, Ending.SESSION_ENDED_CONNECTION_HELD)).contains("the reply so far").doesNotContain("refused");
    }

    @Test
    @DisplayName("one of no declared length is refused when the connection goes before the session is ended, since anybody on the way could have cut it")
    void refusesACutConnection() throws IOException {
        assertThat(read(NO_LENGTH, Ending.CONNECTION_CUT)).contains("refused: ").contains("cut short");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Ending.class)
    @DisplayName("one of its declared length is read however the connection ends")
    void readsADeclaredLength(Ending ending) throws IOException {
        assertThat(read(WHOLE, ending)).contains("the reply so far").doesNotContain("refused");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Ending.class)
    @DisplayName("one shorter than its declared length is refused however the connection ends")
    void refusesFewerThanDeclared(Ending ending) throws IOException {
        assertThat(read(MORE_DECLARED, ending)).contains("refused: Server closed connection");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Ending.class)
    @DisplayName("one without its last chunk is refused however the connection ends")
    void refusesAMissingLastChunk(Ending ending) throws IOException {
        assertThat(read(NO_LAST_CHUNK, ending)).contains("refused: Server closed connection");
    }
}
