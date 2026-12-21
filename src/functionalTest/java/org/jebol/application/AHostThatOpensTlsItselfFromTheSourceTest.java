package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.eval.crypto.CoreCertificateAuthority;
import org.jebol.domain.host.CertificateAuthority;
import org.jebol.domain.host.JvmDigests;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.WholeConnectionTls;
import org.jebol.domain.value.Lists;
import org.jebol.tls.HostOpenedTls;
import org.jebol.tls.Ipv4Loopback;
import org.jebol.tls.LocalTlsServer;
import org.jebol.tls.LocalTlsServer.Identity;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AHostThatOpensTlsItselfFromTheSourceTest {

    private static final Instant FIXTURE_TIME = Instant.parse("2030-06-01T12:00:00Z");
    private static final Duration HANDSHAKE_TIMEOUT = Duration.ofSeconds(60);
    private static final String TLS_1_3 = "TLSv1.3";

    private final TestCertificates fixtures = new TestCertificates();
    private final StringBuilder printed = new StringBuilder();
    private final WholeConnectionTls transport = new WholeConnectionTls();
    private final HostOpenedTls network = new HostOpenedTls(AnInterpreter.socket(), transport);

    @AfterEach
    void closeTheRelays() throws Exception {
        network.closeRelays();
    }

    private Interpreter makeAnInterpreter() {
        return Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withNetwork(network)
                        .withSecureTransport(transport)
                        .withCertificateAuthority(phonesAuthority()),
                printed::append,
                Bounds.standard()
                        .withTimeLimit(HANDSHAKE_TIMEOUT)
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)
                        .grant(HostService.CERTIFICATES));
    }

    private Identity identityWithTheRsaKey(String... chain) {
        return new Identity(fixtures.chain(chain), fixtures.readTheKey("localhost-rsa-key", "RSA"));
    }

    private String run(String source) {
        Interpreter interpreter = makeAnInterpreter();
        interpreter.defineNewWordsIn(source);
        String shown = interpreter.display(interpreter.run(source));
        return shown.substring(1, shown.length() - 1);
    }

    private String openAndSayWhatHappened(String host, int port) {
        return run(String.format("""
                happened: copy []
                reason: none
                body: copy {}
                outcome: try [
                    secure: open tls://%s:%d
                    secure/awake: func [event] [
                        append happened event/type
                        switch event/type [
                            connect [write event/port {GET / HTTP/1.0^M^/^M^/}]
                            wrote [read event/port]
                            read [read event/port]
                            error [reason: form event/port/extra/error/arg1 return true]
                            close [body: to string! event/port/data return true]
                        ]
                        false
                    ]
                    wait [secure 30]
                    close secure
                ]
                either error? outcome [rejoin [outcome/type { } outcome/id { | } form outcome/arg1]] [
                    rejoin [form happened { | } any [reason find/tail body {^M^/^M^/} body]]
                ]""", host, port));
    }

    @Test
    @DisplayName("a server it trusts connects, takes what the script writes and hands back its answer, with the events of a host that runs TLS itself")
    void converses() throws Exception {
        try (LocalTlsServer server = new LocalTlsServer(identityWithTheRsaKey("localhost-rsa", "test-intermediate"), TLS_1_3)) {
            assertThat(openAndSayWhatHappened("localhost", server.port()))
                    .startsWith("connect wrote read ").endsWith("close | " + LocalTlsServer.PAGE_BODY);
            assertThat(server.requestsReceived()).isEqualTo(1);
            assertThat(server.serverNamesSent()).containsExactly("localhost");
        }
    }

    @ParameterizedTest(name = "{0}, for {1}")
    @CsvSource(delimiter = '|', value = {
            "other-host test-intermediate        | localhost | the certificate does not name localhost",
            "other-host test-intermediate        | 127.0.0.1 | the certificate does not name 127.0.0.1",
            "self-signed                         | localhost | no trusted authority vouches for localhost",
            "one-day test-intermediate           | localhost | a certificate for localhost has expired",
    })
    @DisplayName("a server it does not trust ends the handshake with the error event and reason a host that runs TLS itself gives, and nothing is sent")
    void endsSayingWhy(String chain, String host, String reason) throws Exception {
        try (LocalTlsServer server = new LocalTlsServer(identityWithTheRsaKey(chain.split(" ")), TLS_1_3)) {
            assertThat(openAndSayWhatHappened(host, server.port())).isEqualTo("error | " + reason);
            server.awaitAllConnectionsClosed(HANDSHAKE_TIMEOUT);
            assertThat(server.requestsReceived()).isZero();
        }
    }

    @Test
    @DisplayName("a listening server answers its own client in one script, with the events and answer of a host that runs TLS itself")
    void answersItsOwnClient(@TempDir Path root) throws IOException {
        for (String name : new String[] {"localhost-rsa.pem", "test-intermediate.pem", "localhost-rsa.key"}) {
            Files.write(root.resolve(name), readResource("/org/jebol/tls/" + name));
        }
        String script = new String(readResource("/tls/listening/secure-hello.r3"), StandardCharsets.UTF_8)
                .replace("fixtures: %../../org/jebol/tls/", "fixtures: %/");
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(root))
                        .withNetwork(network)
                        .withSecureTransport(transport)
                        .withCertificateAuthority(phonesAuthority()),
                printed::append,
                Bounds.standard()
                        .withTimeLimit(HANDSHAKE_TIMEOUT)
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)
                        .grant(HostService.CERTIFICATES)
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY));
        interpreter.defineNewWordsIn(script);

        interpreter.run(script);

        assertThat(printed.toString())
                .contains("[listening #(true) #(true) client connect client wrote client read ")
                .contains("Hello from Rebol using TLS v1.3");
        assertThat(transport.claimServer(0)).isEmpty();
    }

    @Test
    @DisplayName("the checks a phone's simulator runs print what they expect, its own server trusted, mistrusted twice, and an upgrade refused")
    void runsThePhonesChecks(@TempDir Path root) throws IOException {
        for (String name : new String[] {"localhost-rsa.pem", "test-intermediate.pem", "localhost-rsa.key",
                "other-host.pem", "self-signed.pem"}) {
            Files.write(root.resolve(name), readResource("/org/jebol/tls/" + name));
        }
        String script = new String(readResource("/tls/whole-connection/checks.r3"), StandardCharsets.UTF_8);
        String expected = new String(readResource("/tls/whole-connection/checks.txt"), StandardCharsets.UTF_8);
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(root))
                        .withNetwork(network)
                        .withSecureTransport(transport)
                        .withCertificateAuthority(phonesAuthority()),
                printed::append,
                Bounds.standard()
                        .withTimeLimit(HANDSHAKE_TIMEOUT)
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)
                        .grant(HostService.CERTIFICATES)
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY));
        interpreter.defineNewWordsIn(script);

        String outcome = interpreter.display(interpreter.run(script));

        assertThat(printed.toString().lines().filter(line -> line.startsWith("[")))
                .as(outcome)
                .containsExactlyElementsOf(expected.lines().collect(Lists.snapshot()));
    }

    private CertificateAuthority phonesAuthority() {
        return new CoreCertificateAuthority(fixtures.readTheDers("test-root"), () -> FIXTURE_TIME, new JvmDigests());
    }

    private static byte[] readResource(String path) throws IOException {
        try (InputStream in = AHostThatOpensTlsItselfFromTheSourceTest.class.getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return in.readAllBytes();
        }
    }

    @Test
    @DisplayName("a connection already open is not upgraded, as SMTP's STARTTLS asks, and the error says this host cannot")
    void refusesAnUpgrade() throws Exception {
        try (ServerSocket plain = new ServerSocket(0, 1, Ipv4Loopback.address())) {
            TestThreads.start(() -> {
                try (Socket accepted = plain.accept()) {
                    accepted.getInputStream().transferTo(accepted.getOutputStream());
                } catch (Exception ended) {
                    return;
                }
            });
            assertThat(run(String.format("""
                    conn: open tcp://127.0.0.1:%d
                    conn/awake: func [event] [
                        if event/type = 'lookup [open event/port]
                        event/type = 'connect
                    ]
                    wait [conn 30]
                    unless open? conn [do make error! {the plain connection did not open}]
                    reason: none
                    upgraded: open compose [scheme: 'tls conn: (conn)]
                    upgraded/awake: func [event] [
                        if event/type = 'error [reason: form event/port/extra/error/arg1]
                        true
                    ]
                    wait [upgraded 30]
                    close conn
                    reason""", plain.getLocalPort())))
                    .isEqualTo("this host opens TLS only on a new connection, so it cannot upgrade one already open");
        }
    }
}
