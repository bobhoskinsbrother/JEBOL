package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheSpotifySignInTest {

    private static final Pattern STATE = Pattern.compile("[?&]state=([A-Za-z0-9_-]+)");
    private static final Pattern CHALLENGE = Pattern.compile("[?&]code_challenge=([A-Za-z0-9_-]+)");

    private static String openSignInPage(String credentials) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts(), OutputPort.discard(), Bounds.standard().grant(HostService.CLOCK));
        String source = String.format("""
                spotify: import 'spotify
                opened: none
                lib/browse: func [url] [opened: url do make error! "stop here"]
                try [spotify/authorize [%s]]
                form opened""", credentials);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String find(Pattern wanted, String url) {
        Matcher found = wanted.matcher(url);
        assertThat(found.find()).as(url).isTrue();
        return found.group(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"client-id: {abc}", "client-id: {abc} client-secret: {shh}"})
    @DisplayName("each sign-in carries a state of its own, with a client's secret or without one")
    void carriesFreshState(String credentials) {
        String first = find(STATE, openSignInPage(credentials));

        assertThat(first).hasSizeGreaterThanOrEqualTo(22);
        assertThat(find(STATE, openSignInPage(credentials))).isNotEqualTo(first);
    }

    @Test
    @DisplayName("and without one, a challenge that is new each time and written as the standard asks")
    void carriesFreshChallenge() {
        String first = find(CHALLENGE, openSignInPage("client-id: {abc}"));

        assertThat(first).hasSize(43);
        assertThat(find(CHALLENGE, openSignInPage("client-id: {abc}"))).isNotEqualTo(first);
    }

    @Test
    @DisplayName("a page that sends a code with another state is refused, and shown nothing it sent")
    void refusesAnotherState() throws IOException {
        int port = findFreePort();
        AtomicReference<String> page = new AtomicReference<>("");
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(AnInterpreter.socket()),
                OutputPort.discard(),
                Bounds.standard().withTimeLimit(Duration.ofSeconds(60))
                        .grant(HostService.CLOCK).grant(HostService.NETWORK));
        Thread browser = TestThreads.start(() -> page.set(visit(port,
                "/spotify-callback/?code=1&state=wrong&x=%3Cscript%3E")));
        String source = String.format("""
                spotify: import 'spotify
                lib/browse: func [url] [none]
                spotify/authorize [client-id: {abc} client-secret: {shh} port: %d]""", port);
        interpreter.defineNewWordsIn(source);

        assertThat(interpreter.display(interpreter.run(source))).isEqualTo("_");
        joinUnlessInterrupted(browser);
        assertThat(page.get()).contains("You can close this window").doesNotContain("script").doesNotContain("wrong");
    }

    private static void joinUnlessInterrupted(Thread thread) {
        try {
            thread.join(30_000);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket taken = new ServerSocket(0)) {
            return taken.getLocalPort();
        }
    }

    private static String visit(int port, String path) {
        while (!Thread.currentThread().isInterrupted()) {
            try (Socket client = new Socket(InetAddress.getByName("127.0.0.1"), port)) {
                client.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                InputStream in = client.getInputStream();
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException notListeningYet) {
                Thread.onSpinWait();
            }
        }
        return "";
    }
}
