package org.jebol.application;

import org.jebol.adapter.host.JavaCertificateAuthority;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tls.Ipv4Loopback;
import org.jebol.tls.LocalTlsServer;
import org.jebol.tls.LocalTlsServer.Identity;
import org.jebol.tls.LocalTlsServer.Settings;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(120)
class ARedirectNeverLeavesHttpsTest {

    private static final Instant FIXTURE_TIME = Instant.parse("2030-06-01T12:00:00Z");
    private static final Settings TLS_1_3 = Settings.speaking("TLSv1.3");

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

    private Identity localhost() {
        return new Identity(fixtures.chain("localhost-rsa", "test-intermediate"),
                fixtures.readTheKey("localhost-rsa-key", "RSA"));
    }

    @Test
    @DisplayName("a redirect from https to http is an error a script can catch, and the http server is never connected to")
    void refusesARedirectToHttp() throws Exception {
        try (ServerSocket inTheClear = new ServerSocket(0, 50, Ipv4Loopback.address());
             LocalTlsServer secure = new LocalTlsServer(localhost(),
                     TLS_1_3.redirectingTo("http://localhost:" + inTheClear.getLocalPort() + "/"))) {

            assertThat(run("select try [read https://localhost:" + secure.port() + "/] 'arg1"))
                    .contains("Redirect from HTTPS to HTTP refused");

            assertThat(secure.requestsReceived()).isEqualTo(1);
            inTheClear.setSoTimeout(1);
            assertThatThrownBy(inTheClear::accept).isInstanceOf(SocketTimeoutException.class);
        }
    }

    @Test
    @DisplayName("a redirect from https to https is followed")
    void followsARedirectToHttps() throws Exception {
        try (LocalTlsServer arrived = new LocalTlsServer(localhost(), TLS_1_3);
             LocalTlsServer first = new LocalTlsServer(localhost(),
                     TLS_1_3.redirectingTo("https://localhost:" + arrived.port() + "/"))) {

            assertThat(run("read https://localhost:" + first.port() + "/")).contains(LocalTlsServer.PAGE_BODY);
        }
    }
}
