package dev.jebol.application;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheInstalledAppTellsOfANewerVersionTest {

    private static final String RELEASE = System.getProperty("jebol.release");
    private static final String NEWER = "99.0.0.1";
    private static final String SAID = "find get-face face-of 'newer-version {" + NEWER + "}";

    @TempDir
    Path scratch;

    private final Queue<String> asked = new ConcurrentLinkedQueue<>();
    private final CountDownLatch mayAnswer = new CountDownLatch(1);
    private HttpServer site;
    private String newest = NEWER + "\n";
    private int status = 200;
    private TheDevtoolsApp app;
    private boolean isOpen;

    @BeforeEach
    void startTheSite() throws IOException {
        site = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        site.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        site.createContext("/newest-version.txt", this::answer);
        site.createContext("/silent", this::answerWhenAllowed);
        site.start();
        app = TheDevtoolsApp.copiedInto(scratch);
    }

    @AfterEach
    void stopTheSite() {
        mayAnswer.countDown();
        site.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        exchange.getRequestHeaders().forEach((name, values) -> asked.add(name + ": " + String.join(",", values)));
        byte[] body = newest.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().flush();
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private void answerWhenAllowed(HttpExchange exchange) throws IOException {
        try {
            asked.add("silent");
            mayAnswer.await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        exchange.close();
    }

    private String onTheSite(String path) {
        return "http://127.0.0.1:" + site.getAddress().getPort() + "/" + path;
    }

    private void openInstalled(String address) {
        app.beforeOpening("""
                is-installed-app: does [true]
                newer-versions/address: %s
                browsed: none
                browse: func [address] [browsed: address]
                """.formatted(address));
        if (isOpen) {
            app.openWindowAgain();
        } else {
            app.openWindow();
            isOpen = true;
        }
    }

    private void openInstalled() {
        openInstalled(onTheSite("newest-version.txt"));
    }

    private void waitUntilItHasLooked() {
        app.waitUntil("none? newer-versions/request");
    }

    private boolean isShown(String face) {
        return app.answerTo("true? find map-each face get in face-of 'versions 'faces [select face 'name] '" + face)
                .contains("true");
    }

    @Test
    @DisplayName("the start page names a newer version and the one that is here, and its button opens the download page")
    void tellsOfANewerVersion() {
        openInstalled();
        app.waitUntil(SAID);

        assertThat(app.answerTo("get-face face-of 'newer-version")).contains(NEWER, RELEASE);
        assertThat(isShown("newer-version") && isShown("get-newer")).isTrue();
        app.answerTo("press 'get-newer");
        assertThat(app.answerTo("browsed")).contains("https://jebol.dev/start/download.html");
    }

    @ParameterizedTest
    @CsvSource({"3.22.4.9", "0.0.0.1", "not a version", "99.0", "99.0.0.1.2", "999.0.0.1", "<html>99.0.0.1</html>"})
    @DisplayName("nothing is said of an older version, nor of what is not one")
    void saysNothingOfAnythingElse(String read) {
        newest = read;
        openInstalled();
        waitUntilItHasLooked();

        assertThat(asked).isNotEmpty();
        assertThat(isShown("newer-version")).isFalse();
    }

    @Test
    @DisplayName("nothing is said of the version that is here")
    void saysNothingOfItsOwn() {
        newest = RELEASE;
        openInstalled();
        waitUntilItHasLooked();

        assertThat(asked).isNotEmpty();
        assertThat(isShown("newer-version")).isFalse();
    }

    @Test
    @DisplayName("what it asks with says neither who asks nor of which system")
    void saysNothingOfThePerson() {
        openInstalled();
        app.waitUntil(SAID);

        assertThat(asked).contains("User-agent: JEBOL Devtools");
        assertThat(asked.stream().map(header -> header.replaceFirst(":.*", "").toLowerCase()).toList())
                .isSubsetOf(List.of("host", "accept", "accept-charset", "accept-encoding", "user-agent"));
    }

    @Test
    @DisplayName("the window works while the site is silent")
    void doesNotNeedTheSite() {
        openInstalled(onTheSite("silent"));
        app.waitUntil("newer-versions/request  newer-versions/request/state/state = 'reading-headers");
        app.answerTo("before: now/precise  loop 5 [take-turn]");
        assertThat(app.answerTo("0:00:05 > difference now/precise before")).contains("true");
        assertThat(asked).containsExactly("silent");
        assertThat(isShown("newer-version")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a site that refuses or is not there is not an error, and is asked again by the next window")
    void looksAgainAfterAFailure(boolean isThere) {
        openInstalled(isThere ? onTheSite("gone") : "http://127.0.0.1:1/newest-version.txt");
        waitUntilItHasLooked();
        assertThat(isShown("newer-version")).isFalse();

        openInstalled();
        app.waitUntil(SAID);
    }

    @Test
    @DisplayName("a window opened within a day says it without asking again, and one opened after a day asks")
    void asksOnceADay() {
        openInstalled();
        app.waitUntil(SAID);
        asked.clear();

        openInstalled();
        app.answerTo("loop 3 [take-turn]");
        assertThat(isShown("newer-version")).isTrue();
        assertThat(asked).isEmpty();

        app.answerTo("newer-versions/looked: now - 1 - 0:01  newer-versions/keep-choices");
        openInstalled();
        waitUntilItHasLooked();
        assertThat(asked).isNotEmpty();
    }

    @Test
    @DisplayName("switched off it asks nothing and says nothing, and that is remembered until it is switched on")
    void isSwitchedOff() {
        openInstalled();
        app.waitUntil(SAID);
        asked.clear();

        app.answerTo("set-face face-of 'tell-of-newer false  press 'tell-of-newer");
        assertThat(isShown("newer-version")).isFalse();
        app.answerTo("newer-versions/looked: none  newer-versions/keep-choices");
        openInstalled();
        app.answerTo("loop 3 [take-turn]");
        assertThat(app.answerTo("is-chosen 'tell-of-newer")).contains("false");
        assertThat(isShown("newer-version")).isFalse();
        assertThat(asked).isEmpty();

        app.answerTo("set-face face-of 'tell-of-newer true  press 'tell-of-newer");
        app.waitUntil(SAID);
        assertThat(isShown("newer-version")).isTrue();
    }

    @Test
    @DisplayName("run from its jar it asks nothing, and has no switch for it")
    void onlyAnInstalledAppLooks() {
        app.beforeOpening("newer-versions/address: " + onTheSite("newest-version.txt"));
        app.openWindow();
        app.answerTo("loop 3 [take-turn]");

        assertThat(asked).isEmpty();
        assertThat(isShown("tell-of-newer")).isFalse();
    }

    @Test
    @DisplayName("the app's version is JEBOL's release, in its window and with its build in app.reb")
    void isJebolsRelease() {
        app.load("window.reb");

        assertThat(app.answerTo("newer-versions/own")).contains(RELEASE);
        assertThat(app.answerTo("""
                declared: transcode read %app.reb
                ajoin [select declared to set-word! 'version "." select declared to set-word! 'build]"""))
                .contains(RELEASE);
    }
}
