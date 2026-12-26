package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.domain.host.HostService;
import dev.jebol.tls.Ipv4Loopback;
import dev.jebol.tls.TestCertificates;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class ATlsServerLetsGoOfIdleClientsTest {

    private static final Instant FIXTURE_TIME = Instant.parse("2030-06-01T12:00:00Z");
    private static final int SECONDS_TO_WAIT = 30;
    private static final int END_OF_STREAM = -1;

    private final TestCertificates fixtures = new TestCertificates();
    private final CompletableFuture<Integer> listeningOn = new CompletableFuture<>();

    @TempDir
    private Path root;

    @BeforeEach
    void copyServersCertificates() throws IOException {
        for (String name : new String[] {"localhost-rsa.pem", "test-intermediate.pem", "localhost-rsa.key"}) {
            try (InputStream in = getClass().getResourceAsStream("/dev/jebol/tls/" + name)) {
                assertThat(in).as(name).isNotNull();
                Files.write(root.resolve(name), in.readAllBytes());
            }
        }
    }

    private String serve(String handshakeTime, String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(root))
                        .withNetwork(AnInterpreter.socket())
                        .withCertificateAuthority(new JavaCertificateAuthority(
                                fixtures.trustOnly("test-root"), Clock.fixed(FIXTURE_TIME, ZoneOffset.UTC))),
                text -> text.strip().lines().filter(line -> line.matches("[0-9]+"))
                        .map(Integer::parseInt).forEach(listeningOn::complete),
                AnInterpreter.stretchForThePlatform(Bounds.standard()
                        .withTimeLimit(Duration.ofSeconds(60))
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)
                        .grant(HostService.CERTIFICATES)
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY)));
        String whole = String.format("""
                server: open [
                    scheme: 'tls port: 0 %s
                    config: [
                        certificates: [%%localhost-rsa.pem %%test-intermediate.pem]
                        private-key: %%localhost-rsa.key
                    ]
                ]
                port-number: query server/state/tcp-port 'local-port
                """, handshakeTime) + source;
        interpreter.defineNewWordsIn(whole);
        return interpreter.display(interpreter.run(whole));
    }

    @Test
    @DisplayName("one still silent when its time to shake hands is over is let go when the next one comes")
    void letsGoOfSilentClient() {
        assertThat(serve("handshake-time: 0:0:0", """
                next-one: none
                silent: open join tcp://127.0.0.1: port-number
                silent/awake: func [event] [
                    switch event/type [
                        lookup [open event/port]
                        connect [
                            read event/port
                            next-one: open join tcp://127.0.0.1: port-number
                            next-one/awake: func [event] [if event/type = 'lookup [open event/port] false]
                        ]
                        close [return true]
                    ]
                    false
                ]
                also port? wait [silent 20] close server/state/tcp-port""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("one within its time is kept, and another is served beside it")
    void keepsClientWithinItsTime() {
        assertThat(serve("", """
                let-go?: false
                answer: none
                silent: open join tcp://127.0.0.1: port-number
                silent/awake: func [event] [
                    switch event/type [
                        lookup [open event/port]
                        connect [read event/port return true]
                        close [let-go?: true]
                    ]
                    false
                ]
                wait [silent 20]
                client: open join tls://localhost: port-number
                client/awake: func [event] [
                    switch event/type [
                        connect [write event/port "GET / HTTP/1.0^M^/^M^/"]
                        wrote [read event/port]
                        read [answer: to string! event/port/data close event/port return true]
                        error [return true]
                    ]
                    false
                ]
                wait [client 20]
                close server/state/tcp-port
                reduce [let-go? string? find answer "Hello from Rebol"]""")).isEqualTo("[#(false) #(true)]");
    }

    @Test
    @DisplayName("one that leaves before it has shaken hands is let go")
    void letsGoOfOneThatLeft() throws Exception {
        TestThreads.start(() -> serve("", "print port-number wait 30"));

        try (Socket leaving = new Socket(Ipv4Loopback.address(),
                listeningOn.get(SECONDS_TO_WAIT, TimeUnit.SECONDS))) {
            leaving.setSoTimeout((int) TimeUnit.SECONDS.toMillis(SECONDS_TO_WAIT));
            leaving.shutdownOutput();

            assertThat(leaving.getInputStream().read()).isEqualTo(END_OF_STREAM);
        }
    }
}
