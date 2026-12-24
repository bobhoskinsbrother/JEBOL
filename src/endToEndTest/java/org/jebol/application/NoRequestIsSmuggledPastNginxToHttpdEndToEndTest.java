package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.host.HostService;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "nginx in Docker has to reach a server on the machine itself")
class NoRequestIsSmuggledPastNginxToHttpdEndToEndTest {

    private static final String SMUGGLED = "GET /smuggled.html HTTP/1.1\r\nHost: here\r\n\r\n";
    private static final String VICTIMS = "GET /victim.html HTTP/1.1\r\nHost: here\r\nConnection: close\r\n\r\n";

    private final StringBuffer printed = new StringBuffer();

    private Interpreter interpreter;
    private AnNginxInDocker nginx;

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String findAddressOfThisMachine() throws IOException {
        return NetworkInterface.networkInterfaces()
                .flatMap(NetworkInterface::inetAddresses)
                .filter(Inet4Address.class::isInstance)
                .filter(address -> !address.isLoopbackAddress())
                .map(InetAddress::getHostAddress)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("this machine has no address but its loopback one"));
    }

    @BeforeEach
    void putNginxInFront(@TempDir Path root) throws IOException, InterruptedException {
        for (String name : new String[] {"page", "victim", "smuggled"}) {
            Files.write(root.resolve(name + ".html"), ("the " + name).getBytes(StandardCharsets.UTF_8));
        }
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(root))
                        .withNetwork(AnInterpreter.socket()),
                printed::append,
                Bounds.standard()
                        .withTimeLimit(Duration.ofSeconds(200))
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY));
        int port = Integer.parseInt(run("""
                import 'httpd
                accepted: 0
                server: serve-http/no-wait [
                    port: 0 root: %/ listen: 0.0.0.0
                    actor: [On-Accept: func [ctx] [accepted: accepted + 1 true]]
                ]
                query server/extra/subport 'local-port"""));
        nginx = new AnNginxInDocker(findAddressOfThisMachine(), port);
    }

    @AfterEach
    void stopBoth() {
        if (nginx != null) {
            nginx.close();
        }
        run("try [close server]");
    }

    private String serveWhile(Callable<String> asking) {
        CompletableFuture<String> answer = CompletableFuture.supplyAsync(() -> {
            try {
                return asking.call();
            } catch (Exception failed) {
                return "failed: " + failed;
            }
        });
        while (!answer.isDone()) {
            run("wait [server server/extra/subport 0.1] server/scheme/check-clients server");
        }
        return answer.join();
    }

    private void assertEachClientGetsItsOwnPage() {
        for (int asked = 0; asked < 3; asked++) {
            assertThat(serveWhile(() -> nginx.ask(VICTIMS))).startsWith("HTTP/1.1 200").endsWith("the victim");
        }
        assertThat(printed.toString()).contains("/victim.html").doesNotContain("GET /smuggled.html");
    }

    @ParameterizedTest(name = "of a {0}")
    @DisplayName("a request hidden in the body, with its length given, is never answered")
    @ValueSource(strings = {"GET", "HEAD", "POST", "PUT", "DELETE"})
    void readsNoRequestFromABody(String method) {
        serveWhile(() -> nginx.ask(method + " /page.html HTTP/1.1\r\nHost: here\r\nConnection: close\r\nContent-Length: "
                + SMUGGLED.length() + "\r\n\r\n" + SMUGGLED));

        assertEachClientGetsItsOwnPage();
    }

    @ParameterizedTest(name = "of a {0}")
    @DisplayName("nor is one hidden in a chunked body, which nginx sends on in its own way")
    @ValueSource(strings = {"GET", "POST"})
    void readsNoRequestFromChunks(String method) {
        serveWhile(() -> nginx.ask(method + " /page.html HTTP/1.1\r\nHost: here\r\nConnection: close\r\n"
                + "Transfer-Encoding: chunked\r\n\r\n" + Integer.toHexString(SMUGGLED.length()) + "\r\n"
                + SMUGGLED + "\r\n0\r\n\r\n"));

        assertEachClientGetsItsOwnPage();
    }

    @Test
    @DisplayName("nginx sends several clients' requests down one connection, or none of this would test anything")
    void sharesOneConnection() {
        assertEachClientGetsItsOwnPage();

        assertThat(run("accepted")).isEqualTo("1");
    }

    @Test
    @DisplayName("an ordinary page and a form's post pass through, one after another")
    void passesOrdinaryRequests() {
        assertThat(serveWhile(() -> nginx.ask("GET /page.html HTTP/1.1\r\nHost: here\r\nConnection: close\r\n\r\n")))
                .startsWith("HTTP/1.1 200").endsWith("the page");
        assertThat(serveWhile(() -> nginx.ask("POST /page.html HTTP/1.1\r\nHost: here\r\nConnection: close\r\n"
                + "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: 3\r\n\r\na=1")))
                .startsWith("HTTP/1.1 200");
        assertEachClientGetsItsOwnPage();
    }
}
