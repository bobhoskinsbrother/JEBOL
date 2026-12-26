package dev.jebol.domain.eval;

import com.sun.net.httpserver.HttpServer;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import dev.jebol.application.Bounds;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it serves from the JDK's com.sun.net.httpserver, which Android does not have")
class ReadingHttpFromALocalServerFromTheSourceTest {

    private HttpServer server;
    private int port;
    private final AtomicInteger requestsServed = new AtomicInteger();

    @BeforeEach
    void serveThePagesTheseTestsRead() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestsServed.incrementAndGet();
            byte[] body;
            int status;
            switch (exchange.getRequestURI().getPath()) {
                case "/" -> {
                    status = 200;
                    body = "hello".getBytes(StandardCharsets.UTF_8);
                }
                case "/lines" -> {
                    status = 200;
                    body = "one\ntwo\n".getBytes(StandardCharsets.UTF_8);
                }
                case "/missing" -> {
                    status = 404;
                    body = "gone".getBytes(StandardCharsets.UTF_8);
                }
                default -> {
                    status = 404;
                    body = new byte[0];
                }
            }
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream response = exchange.getResponseBody()) {
                response.write(body);
            }
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterEach
    void stopServing() {
        server.stop(0);
    }

    private static Interpreter reachingTheNetwork() {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(AnInterpreter.socket()),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK));
    }

    private String answerTo(String source) {
        Interpreter interpreter = reachingTheNetwork();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String urlFor(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    @Test
    @DisplayName("reading an http url answers the body the server sent")
    void answersTheBodyTheServerSent() {
        assertThat(answerTo("read " + urlFor("/"))).isEqualTo("\"hello\"");
        assertThat(requestsServed.get()).isOne();
    }

    @Test
    @DisplayName("/lines answers the body's lines, each marked to start a line as a real 3.22.5 marks them")
    void linesAnswersTheBodysLines() {
        assertThat(answerTo(String.format("""
                l: read/lines %s
                reduce [length? l l/1 l/2]""", urlFor("/lines"))))
                .isEqualTo("""
                        [2
                        "one"
                        "two"]""");
    }

    @Test
    @DisplayName("/part answers the first characters")
    void partAnswersTheFirstCharacters() {
        assertThat(answerTo("read/part " + urlFor("/") + " 3")).isEqualTo("\"hel\"");
    }

    @Test
    @DisplayName("/all answers the status and the body of a page that is not there")
    void allAnswersTheStatusAndBodyOfAPageThatIsNotThere() {
        assertThat(answerTo(String.format("""
                res: read/all %s
                reduce [res/1 to string! res/3]""", urlFor("/missing"))))
                .isEqualTo("[404 \"gone\"]");
    }

    @Test
    @DisplayName("reading a page that is not there raises rather than answering it")
    void readingAPageThatIsNotThereRaises() {
        assertThat(answerTo("error? try [read " + urlFor("/missing") + "]"))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("with net refused, the read is refused naming the address, and nothing is requested")
    void withNetRefusedTheReadIsRefused() {
        assertThat(answerTo(String.format("""
                secure [net throw]
                failure: try [read %s]
                reduce [failure/id failure/arg1]""", urlFor("/"))))
                .isEqualTo(String.format("[security tcp://127.0.0.1:%d]", port));
        assertThat(requestsServed.get()).isZero();
    }
}
