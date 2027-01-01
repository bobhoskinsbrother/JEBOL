package dev.jebol.adapter.web;

import dev.jebol.application.Bounds;
import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.PasswordInput;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.PointerFlag;
import dev.jebol.domain.host.ScreenEvent;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Value;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class WebScreenServerFromTheSourceTest {

    private WebScreenServer serving;
    private OneSurfaceScreen screen;
    private HttpClient client;
    private final AtomicLong millisecondsNow = new AtomicLong();

    @BeforeEach
    void startServing() throws IOException {
        serving = WebScreenServer.on(0, new ClasspathFiles());
        screen = PageScreen.showTo(serving, new ClasspathFiles(), millisecondsNow::get);
        serving.reportTo(screen);
        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build();
    }

    private java.io.InputStream pictureStream;

    @AfterEach
    void stopServing() throws IOException {
        if (pictureStream != null) {
            pictureStream.close();
        }
        serving.close();
    }

    private void openThePageInABrowser() throws Exception {
        pictureStream = openThePictureStream();
    }

    private void openThePageInABrowser(int wide, int high) throws Exception {
        openThePageInABrowser();
        post("event", """
                {"type":"measure","wide":%d,"high":%d}""".formatted(wide, high));
    }

    private String waitForTheNextPicture() throws IOException {
        return waitForTheNext("event: paint");
    }

    private String waitForTheNextTitle() throws IOException {
        return waitForTheNext("event: title");
    }

    private String waitForTheNext(String event) throws IOException {
        StringBuilder message = new StringBuilder();
        while (true) {
            int startsAt = message.indexOf(event);
            if (startsAt >= 0 && message.indexOf("\n\n", startsAt) >= 0) {
                return message.toString();
            }
            int octet = pictureStream.read();
            if (octet < 0) {
                return message.toString();
            }
            message.append((char) octet);
        }
    }

    private Interpreter makeAnInterpreterOnThisScreen() {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create(serving.address() + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private int post(String path, String body) throws Exception {
        URI where = URI.create(serving.address() + path);
        HttpResponse<String> answer = client.send(
                HttpRequest.newBuilder(where)
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        lastPostSaid = "POST %s -> %d [%s]".formatted(
                where, answer.statusCode(), answer.body().strip());
        return answer.statusCode();
    }

    private void leaveThePageFor(long milliseconds) throws Exception {
        assertThat(post("event", """
                {"type":"close"}""")).as("%s", lastPostSaid).isEqualTo(204);
        millisecondsNow.addAndGet(milliseconds);
    }

    private String lastPostSaid = "nothing posted yet";

    private static String pointerPosted(String change, Object across, Object down) {
        return """
                {"type":"pointer","change":"%s","id":1,"at":1000,"across":%s,"down":%s,\
                "button":"main","pointer":"mouse","control":0,"shift":0}""".formatted(change, across, down);
    }

    private static ScreenEventDetail.Pointer plainAt(int across, int down) {
        return new ScreenEventDetail.Pointer(across, down, Set.of());
    }

    private java.io.InputStream openThePictureStream() throws Exception {
        HttpResponse<java.io.InputStream> streaming = client.send(
                HttpRequest.newBuilder(URI.create(serving.address() + "paint")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        java.io.InputStream stream = streaming.body();
        stream.read();
        return stream;
    }

    @Nested
    @DisplayName("the page it serves")
    class ThePage {

        @Test
        @DisplayName("a browser receives the current function keys on connection and can release them later")
        @Timeout(20)
        void receivesTheCapturedFunctionKeys() throws Exception {
            serving.captureFunctionKeys(List.of("f5", "f8"));

            try (var browser = new BufferedReader(
                    new InputStreamReader(openThePictureStream(), StandardCharsets.UTF_8))) {
                assertThat(browser.readLine()).isEqualTo(" listening");
                assertThat(browser.readLine()).isEmpty();
                assertThat(browser.readLine()).isEqualTo("event: function-keys");
                assertThat(browser.readLine()).isEqualTo("""
                        data: {"type":"function-keys","keys":["f5","f8"]}""");
                assertThat(browser.readLine()).isEmpty();

                serving.captureFunctionKeys(List.of());

                assertThat(browser.readLine()).isEqualTo("event: function-keys");
                assertThat(browser.readLine()).isEqualTo("""
                        data: {"type":"function-keys","keys":[]}""");
                assertThat(browser.readLine()).isEmpty();
            }
        }

        @Test
        @DisplayName("a browser is told where a password is typed, so that its password manager can fill it in")
        @Timeout(20)
        void receivesWhereAPasswordIsTyped() throws Exception {
            try (var browser = new BufferedReader(
                    new InputStreamReader(openThePictureStream(), StandardCharsets.UTF_8))) {
                assertThat(browser.readLine()).isEqualTo(" listening");
                assertThat(browser.readLine()).isEmpty();

                serving.takePassword(new PasswordInput(1, 2, 30, 40, false));

                assertThat(browser.readLine()).isEqualTo("event: typing");
                assertThat(browser.readLine()).contains("""
                        "password":{"left":1,"top":2,"wide":30,"high":40,"holdsText":false}""");
            }
        }

        @Test
        @DisplayName("is HTML, and says so")
        @Timeout(20)
        void isHtml() throws Exception {
            HttpResponse<String> page = get("");

            assertThat(page.statusCode()).isEqualTo(200);
            assertThat(page.headers().firstValue("Content-Type").orElseThrow())
                    .contains("text/html");
        }

        @Test
        @DisplayName("holds a canvas and the scripts that paint on it, and no script of its own")
        @Timeout(20)
        void holdsACanvasAndTheScript() throws Exception {
            String page = get("").body();

            assertThat(page).contains("<canvas");
            assertThat(page).contains("""
                    <script src="jebol-screen.js">""", """
                    <script src="jebol-input.js">""", """
                    <script src="jebol-served-page.js">""");
            assertThat(page).doesNotContain("<script>");
            assertThat(get("jebol-served-page.js").body()).contains("EventSource('paint')");
        }

        @Test
        @DisplayName("is at its own address alone: one beneath it that names nothing is not found")
        @Timeout(20)
        void isNotFoundAtAnotherAddress() throws Exception {
            assertThat(get("").statusCode()).isEqualTo(200);
            assertThat(get("nothing-here").statusCode()).isEqualTo(404);
            assertThat(get("nothing/here.html").statusCode()).isEqualTo(404);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "paint", "event", "jebol-screen.js", "NotoSans-Regular.ttf", "guessed/", "guessed/event"})
        @DisplayName("answers nothing at an address without its key, so nobody who has not been given it sees or drives the app")
        @Timeout(20)
        void answersNothingWithoutItsKey(String path) throws Exception {
            URI withoutKey = URI.create(serving.address()).resolve("/" + path);

            assertThat(client.send(HttpRequest.newBuilder(withoutKey).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
            assertThat(client.send(HttpRequest.newBuilder(withoutKey)
                            .POST(HttpRequest.BodyPublishers.ofString("{}")).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
            assertThat(serving.isConnected()).isFalse();
        }

        @Test
        @DisplayName("a POST without the key receives an empty 404 and the connection can carry the next request")
        @Timeout(20)
        void refusesAPostAndReadsTheNextRequest() throws IOException {
            URI page = URI.create(serving.address());
            String body = "[\"" + "a".repeat(32 * 1024) + "\"]";
            String requests = String.format(Locale.ROOT, """
                    POST /jebol-screen.js HTTP/1.1\r
                    Host: %1$s\r
                    Content-Length: %2$d\r
                    \r
                    %3$sGET /paint HTTP/1.1\r
                    Host: %1$s\r
                    Connection: close\r
                    \r
                    """, page.getRawAuthority(), body.length(), body);

            try (Socket browser = new Socket(page.getHost(), page.getPort())) {
                browser.setSoTimeout(5_000);
                browser.getOutputStream().write(requests.getBytes(StandardCharsets.US_ASCII));
                String replies = new String(browser.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
                assertThat(replies.split("\r\n\r\n")).hasSize(2)
                        .allSatisfy(reply -> assertThat(reply).startsWith("HTTP/1.1 404 "));
            }
            assertThat(serving.isConnected()).isFalse();
        }

        @Test
        @DisplayName("has a key of its own each time it is served")
        @Timeout(20)
        void hasAKeyOfItsOwn() throws Exception {
            try (WebScreenServer another = WebScreenServer.on(0, new ClasspathFiles())) {
                assertThat(URI.create(another.address()).getPath()).hasSizeGreaterThan(20)
                        .isNotEqualTo(URI.create(serving.address()).getPath());
            }
        }

        @Test
        @DisplayName("serves every script it names, as javascript")
        @Timeout(20)
        void servesEveryScriptItNames() throws Exception {
            for (String script : List.of("jebol-asks.js", "jebol-navigation.js", "jebol-paint.js",
                    "jebol-screen.js", "jebol-input.js", "jebol-served-page.js")) {
                HttpResponse<String> served = get(script);
                assertThat(served.statusCode()).as(script).isEqualTo(200);
                assertThat(served.headers().firstValue("Content-Type").orElseThrow()).as(script)
                        .contains("text/javascript");
            }
        }

        @Test
        @DisplayName("and nothing it loads comes from anywhere else")
        @Timeout(20)
        void loadsNothingFromElsewhere() throws Exception {
            String page = get("").body();

            assertThat(page).doesNotContainPattern("src=.?(https?:)?//");
            assertThat(page).doesNotContainPattern("url[(].?(https?:)?//");
            assertThat(page).doesNotContain("<link");
            assertThat(page).contains("""
                    <script src="jebol-asks.js">""");
        }
    }

    @Nested
    @DisplayName("with nobody looking")
    class TheEmptyPage {

        @Test
        @DisplayName("the screen has no display, so a script cannot draw on it")
        @Timeout(20)
        void countsNoDisplay() {
            assertThat(serving.isConnected()).isFalse();
            assertThat(screen.hasDisplay()).isFalse();
        }
    }

    @Nested
    @DisplayName("once a browser has opened the picture stream")
    class TheAttachedBrowser {

        @Test
        @DisplayName("the screen has a display")
        @Timeout(20)
        void countsADisplay() throws Exception {
            openThePageInABrowser();

            assertThat(serving.isConnected()).isTrue();
            assertThat(screen.hasDisplay()).isTrue();
        }

        @Test
        @DisplayName("and a paint list crosses whole, clip and opacity included")
        @Timeout(20)
        void thelistCrossesWhole() throws Exception {
            openThePageInABrowser(640, 480);
            Interpreter interpreter = makeAnInterpreterOnThisScreen();
            String script = """
                    view/no-wait make gob! [size: 200x100 color: 10.20.30]""";
            interpreter.defineNewWordsIn(script);
            interpreter.run(script);

            String message = waitForTheNextPicture();
            assertThat(message).contains("event: paint");
            assertThat(message).contains("""
                    "type":"fill",""");
            assertThat(message).contains("""
                    "colour":"#0a141e",""");
            assertThat(message).contains("""
                    "clip":{""");
        }
    }

    @Nested
    @DisplayName("what a posted event carries")
    class WhatAnEventCarries {

        private GobValue theWindow;

        private void showAWindowAt(int across, int down) throws Exception {
            openThePageInABrowser(640, 480);
            Interpreter interpreter = makeAnInterpreterOnThisScreen();
            String opening = """
                    view/no-wait make gob! [size: 100x100 color: 1.1.1]
                    system/view/screen-gob/1/offset: %dx%d""".formatted(across, down);
            interpreter.defineNewWordsIn(opening);
            interpreter.run(opening);
            theWindow = findTheFirstWindowIn(interpreter);
        }

        private GobValue findTheFirstWindowIn(Interpreter interpreter) {
            Value window = interpreter.run("system/view/screen-gob/1").value();
            assertThat(window).isInstanceOf(GobValue.class);
            return (GobValue) window;
        }

        private Optional<ScreenEvent> readWhatIsQueuedAfterPosting(String body) throws Exception {
            assertThat(post("event", body)).as("%s", lastPostSaid).isEqualTo(204);
            return screen.acceptNextEvent();
        }

        private ScreenEvent makeAnEvent(ScreenEventType kind, ScreenEventDetail detail) {
            return new ScreenEvent(kind, theWindow, detail);
        }

        @ParameterizedTest(name = "{0} at {1}x{2} on the page is {3}x{4} in the window")
        @CsvSource({
                "move, 50,  60,  40,  40",
                "down, 50,  60,  40,  40",
                "move, 10,  20,  0,   0",
                "move, 11,  21,  1,   1",
                "move, 108, 118, 98,  98",
                "move, 109, 119, 99,  99",
        })
        @DisplayName("a pointer event counts from the window's top left, the window's place taken off the page's")
        @Timeout(20)
        void countsAPointerEventFromTheWindow(String kind, int pageAcross, int pageDown,
                                              int windowAcross, int windowDown) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(pointerPosted(kind, pageAcross, pageDown)))
                    .contains(makeAnEvent(ScreenEventType.valueOf(kind.toUpperCase(Locale.ROOT)),
                            plainAt(windowAcross, windowDown)));
        }

        @ParameterizedTest(name = "a {0} at {1}x{2}, on no window, is not delivered")
        @CsvSource({
                "move, 9,   19",
                "move, 9,   50",
                "move, 50,  19",
                "move, 110, 120",
                "move, 110, 50",
                "move, 50,  120",
                "move, 0,   0",
                "down, 9,   19",
                "down, 110, 120",
                "up,   0,   0",
        })
        @DisplayName("a pointer event on no window, with no press held, reaches nothing")
        @Timeout(20)
        void dropsAPointerEventOnNoWindow(String kind, int pageAcross, int pageDown) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(pointerPosted(kind, pageAcross, pageDown))).isEmpty();
        }

        @Test
        @DisplayName("a drag that leaves the window still belongs to it, counted from its top left")
        @Timeout(20)
        void keepsADragThatLeavesTheWindowWithIt() throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(pointerPosted("down", 50, 60))).isPresent();
            assertThat(readWhatIsQueuedAfterPosting(pointerPosted("move", 0, 0)))
                    .contains(makeAnEvent(ScreenEventType.MOVE, plainAt(-10, -20)));
            assertThat(readWhatIsQueuedAfterPosting(pointerPosted("up", 200, 300)))
                    .contains(makeAnEvent(ScreenEventType.UP, plainAt(190, 280)));
        }

        @ParameterizedTest(name = "a {0} posted from the page is not delivered")
        @ValueSource(strings = {"resize", "offset"})
        @DisplayName("a page never moves or resizes one window, so a resize or offset posted names none")
        @Timeout(20)
        void dropsAResizeOrOffset(String kind) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"%s","across":5,"down":5}""".formatted(kind))).isEmpty();
        }

        @ParameterizedTest(name = "a {0} of {1} posted from the page reaches the window under it")
        @CsvSource({
                "scroll-line, 30,  SCROLL_LINE",
                "scroll-line, -30, SCROLL_LINE",
                "scroll-page, 10,  SCROLL_PAGE",
                "scroll-page, -10, SCROLL_PAGE",
        })
        @DisplayName("a wheel turn posted from the page reaches the window it happened over, with its amount")
        @Timeout(20)
        void carriesAWheelTurn(String kind, int amount, ScreenEventType expected) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"%s","across":50,"down":60,"amount":%d}""".formatted(kind, amount)))
                    .contains(makeAnEvent(expected, new ScreenEventDetail.Scrolled(50, 60, amount)));
        }

        @Test
        @DisplayName("a zoom posted from the page, as Ctrl and the wheel give one, reaches the window at its place in it")
        @Timeout(20)
        void carriesAZoom() throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"zoom","across":50,"down":60,"amount":1.25,"control":1}"""))
                    .contains(makeAnEvent(ScreenEventType.ZOOM,
                            new ScreenEventDetail.Gestured(40, 40, 1.25, Set.of(PointerFlag.CONTROL))));
        }

        @ParameterizedTest(name = "a wheel turn with {0} is not delivered")
        @ValueSource(strings = {
                "{\"type\":\"scroll-line\",\"down\":60,\"amount\":30}",
                "{\"type\":\"scroll-line\",\"across\":50,\"amount\":30}",
                "{\"type\":\"scroll-line\",\"across\":50,\"down\":60}",
                "{\"type\":\"scroll-line\",\"across\":50,\"down\":60,\"amount\":\"30\"}",
                "{\"type\":\"scroll-line\",\"across\":50,\"down\":60,\"amount\":1.5}",
        })
        @DisplayName("a wheel turn with no place or no whole amount is not delivered at all")
        @Timeout(20)
        void dropsAWheelTurnWithNoPlaceOrAmount(String body) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(body)).isEmpty();
        }

        @Test
        @DisplayName("a wheel turn on no window reaches nothing")
        @Timeout(20)
        void dropsAWheelTurnOnNoWindow() throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"scroll-line","across":0,"down":0,"amount":30}""")).isEmpty();
        }

        @ParameterizedTest(name = "a {0} posted with {1} across and {2} down is not delivered")
        @CsvSource(delimiter = '|', value = {
                "move | \"x\" | 5",
                "move | 5.5   | 5",
                "move | true  | 5",
                "move | 5     | null",
                "down | \"\"  | 5",
                "up   | \"5\" | 5",
        })
        @DisplayName("a pointer event without two whole numbers for where it is is not delivered at all")
        @Timeout(20)
        void dropsAPointerEventWithoutAPlace(String change, String across, String down) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(pointerPosted(change, across, down))).isEmpty();
        }

        @ParameterizedTest(name = "a pointer posted as {0} is not delivered")
        @ValueSource(strings = {
                """
                {"type":"pointer"}""",
                """
                {"type":"pointer","change":"move","id":1,"at":1000,"across":5}""",
                """
                {"type":"pointer","change":"move","id":1,"at":1000,"down":5}""",
        })
        @DisplayName("a pointer event missing its place is not delivered at all")
        @Timeout(20)
        void dropsAPointerEventMissingItsPlace(String body) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(body)).isEmpty();
        }

        @Test
        @DisplayName("a field the page adds that nobody reads is ignored")
        @Timeout(20)
        void ignoresAnExtraField() throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"pointer","change":"move","id":1,"at":1000,"across":15,"down":25,"buttons":1}"""))
                    .contains(makeAnEvent(ScreenEventType.MOVE, plainAt(5, 5)));
        }

        @ParameterizedTest(name = "{0} with code {1} types the character {1}")
        @CsvSource({
                "key,    97",
                "key,    44",
                "key-up, 97",
                "key,    0",
                "key,    13",
                "key,    1114111",
                "key,    128578",
        })
        @DisplayName("a key event carries the character it typed, a comma included")
        @Timeout(20)
        void carriesAKeysCharacter(String kind, int code) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"%s","code":%d}""".formatted(kind, code)))
                    .contains(makeAnEvent(kind.equals("key") ? ScreenEventType.KEY : ScreenEventType.KEY_UP,
                            new ScreenEventDetail.Typed(code)));
        }

        @ParameterizedTest(name = "a key posted with {0} is not delivered")
        @ValueSource(strings = {
                """
                {"type":"key"}""",
                """
                {"type":"key","code":-1}""",
                """
                {"type":"key","code":1114112}""",
                """
                {"type":"key","code":55296}""",
                """
                {"type":"key","code":"a"}""",
                """
                {"type":"key","code":97.5}""",
                """
                {"type":"key","code":"97"}""",
        })
        @DisplayName("a key whose number is no character is not delivered")
        @Timeout(20)
        void dropsAKeyThatIsNoCharacter(String body) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting(body)).isEmpty();
        }

        @ParameterizedTest(name = "{0} named {1} is that key")
        @CsvSource({
                "control,    page-up",
                "control,    left",
                "control,    f12",
                "control-up, page-down",
        })
        @DisplayName("a key that types nothing carries its name from the catalogue")
        @Timeout(20)
        void carriesAControlKeysName(String kind, String named) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"%s","named":"%s"}""".formatted(kind, named)))
                    .contains(makeAnEvent(kind.equals("control") ? ScreenEventType.CONTROL : ScreenEventType.CONTROL_UP,
                            new ScreenEventDetail.NamedKey(named)));
        }

        @Test
        @DisplayName("a key says whether Control and Shift were held")
        @Timeout(20)
        void carriesWhatWasHeld() throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"control","named":"left","control":0,"shift":1}"""))
                    .contains(makeAnEvent(ScreenEventType.CONTROL,
                            new ScreenEventDetail.NamedKey("left", new HeldKeys(false, true))));
            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"key","code":1,"control":1,"shift":0}"""))
                    .contains(makeAnEvent(ScreenEventType.KEY,
                            new ScreenEventDetail.Typed(1, new HeldKeys(true, false))));
        }

        @ParameterizedTest(name = "a control key named {0} is not delivered")
        @ValueSource(strings = {"sideways", "PAGE-UP", "Page-Up", ""})
        @DisplayName("a name the catalogue does not hold, spelt exactly, is not delivered")
        @Timeout(20)
        void dropsAnUnknownName(String named) throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"control","named":"%s"}""".formatted(named))).isEmpty();
        }

        @Test
        @DisplayName("a control key with no name at all is not delivered")
        @Timeout(20)
        void dropsAControlKeyWithNoName() throws Exception {
            showAWindowAt(10, 20);

            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"control"}""")).isEmpty();
        }

        @Test
        @DisplayName("a close carries nothing more, and is delivered once the page has been gone for five seconds")
        @Timeout(20)
        void carriesNothingForAClose() throws Exception {
            showAWindowAt(10, 20);

            leaveThePageFor(4_999);
            assertThat(screen.acceptNextEvent()).isEmpty();

            millisecondsNow.incrementAndGet();
            assertThat(screen.acceptNextEvent())
                    .contains(makeAnEvent(ScreenEventType.CLOSE, new ScreenEventDetail.NothingMore()));
            assertThat(screen.acceptNextEvent()).isEmpty();
        }
    }

    @Nested
    @DisplayName("a page that comes back")
    class ThePageThatComesBack {

        @BeforeEach
        void showAWindow() throws Exception {
            openThePageInABrowser(640, 480);
            Interpreter interpreter = makeAnInterpreterOnThisScreen();
            String opening = """
                    view/no-wait/options make gob! [size: 100x100 color: 10.20.30] [title: "Notes"]""";
            interpreter.defineNewWordsIn(opening);
            interpreter.run(opening);
            waitForTheNextPicture();
        }

        @Test
        @DisplayName("after a reload has its window, and nothing is closed")
        @Timeout(20)
        void keepsItsWindowOverAReload() throws Exception {
            leaveThePageFor(1_000);
            pictureStream.close();
            openThePageInABrowser(640, 480);
            millisecondsNow.addAndGet(60_000);

            assertThat(screen.acceptNextEvent()).isEmpty();
            assertThat(waitForTheNextPicture()).contains("""
                    "colour":"#0a141e",""");
        }

        @Test
        @DisplayName("after its connection dropped is given the picture and the title again, at the size it had")
        @Timeout(20)
        void isPaintedAfterADroppedConnection() throws Exception {
            pictureStream.close();
            openThePageInABrowser();

            assertThat(screen.acceptNextEvent()).isEmpty();
            assertThat(waitForTheNextPicture()).contains("""
                    "colour":"#0a141e",""");
            assertThat(waitForTheNextTitle()).contains("Notes");
        }

        @Test
        @DisplayName("asks again before it is left, while the app has unsaved work")
        @Timeout(20)
        void isGuardedAgain() throws Exception {
            serving.guardLeaving(true);
            pictureStream.close();
            openThePageInABrowser();

            assertThat(waitForTheNext("event: guard")).contains("true");
        }
    }

    @Nested
    @DisplayName("with two windows on the page")
    class TwoWindows {

        private GobValue lower;
        private GobValue upper;

        @BeforeEach
        void showTwoOverlappingWindows() throws Exception {
            openThePageInABrowser(640, 480);
            Interpreter interpreter = makeAnInterpreterOnThisScreen();
            String opening = """
                    lower: view/no-wait make gob! [size: 100x100 color: 1.1.1]
                    lower/offset: 10x20
                    upper: view/no-wait make gob! [size: 100x100 color: 2.2.2]
                    upper/offset: 60x70""";
            interpreter.defineNewWordsIn(opening);
            interpreter.run(opening);
            lower = findTheGobIn(interpreter, "lower");
            upper = findTheGobIn(interpreter, "upper");
        }

        private GobValue findTheGobIn(Interpreter interpreter, String word) {
            Value gob = interpreter.run(word).value();
            assertThat(gob).isInstanceOf(GobValue.class);
            return (GobValue) gob;
        }

        private Optional<ScreenEvent> readWhatIsQueuedAfterPosting(String body) throws Exception {
            assertThat(post("event", body)).as("%s", lastPostSaid).isEqualTo(204);
            return screen.acceptNextEvent();
        }

        @Test
        @DisplayName("a click where only the lower window is reaches the lower window")
        @Timeout(20)
        void reachTheLowerWithAClickOnIt() throws Exception {
            assertThat(readWhatIsQueuedAfterPosting(pointerPosted("down", 20, 30)))
                    .contains(new ScreenEvent(ScreenEventType.DOWN, lower, plainAt(10, 10)));
        }

        @Test
        @DisplayName("a click where both windows are reaches the upper one, opened last")
        @Timeout(20)
        void reachTheUpperWithAClickOnTheOverlap() throws Exception {
            assertThat(readWhatIsQueuedAfterPosting(pointerPosted("down", 80, 90)))
                    .contains(new ScreenEvent(ScreenEventType.DOWN, upper, plainAt(20, 20)));
        }

        @Test
        @DisplayName("a key before any click reaches the upper window, and after a click on the lower, the lower")
        @Timeout(20)
        void sendAKeyWhereTheClickWent() throws Exception {
            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"key","code":97}"""))
                    .contains(new ScreenEvent(ScreenEventType.KEY, upper, new ScreenEventDetail.Typed('a')));
            assertThat(readWhatIsQueuedAfterPosting(pointerPosted("down", 20, 30))).isPresent();
            assertThat(readWhatIsQueuedAfterPosting("""
                    {"type":"key","code":98}"""))
                    .contains(new ScreenEvent(ScreenEventType.KEY, lower, new ScreenEventDetail.Typed('b')));
        }

        @Test
        @DisplayName("a close from the page is one close for each window")
        @Timeout(20)
        void closeBothOnAClose() throws Exception {
            leaveThePageFor(5_000);

            assertThat(screen.acceptNextEvent())
                    .contains(new ScreenEvent(ScreenEventType.CLOSE, lower));
            assertThat(screen.acceptNextEvent())
                    .contains(new ScreenEvent(ScreenEventType.CLOSE, upper));
            assertThat(screen.acceptNextEvent()).isEmpty();
        }
    }

    @Nested
    @DisplayName("what the browser posts back")
    class TheEvents {

        @Test
        @DisplayName("a measurement becomes the screen a script reads")
        @Timeout(20)
        void ameasurementBecomesTheScreen() throws Exception {
            openThePageInABrowser();

            assertThat(post("event", """
                    {"type":"measure","wide":1024,"high":768}""")).isEqualTo(204);

            Interpreter interpreter = makeAnInterpreterOnThisScreen();

            assertThat(interpreter.display(interpreter.run("gui-metric 'screen-size")))
                    .isEqualTo("1024x768");
        }

        @Test
        @DisplayName("and a keypress becomes an event on the same queue")
        @Timeout(20)
        void akeypressBecomesAnEvent() throws Exception {
            openThePageInABrowser(640, 480);
            Interpreter interpreter = makeAnInterpreterOnThisScreen();
            String setUp = """
                    view/no-wait make gob! [size: 100x100 color: 1.1.1]
                    seen: copy []
                    handle-events [
                        name: 'watcher
                        priority: 90
                        handler: func [event] [append seen to word! event/type event]
                    ]""";
            interpreter.defineNewWordsIn(setUp);
            interpreter.run(setUp);

            post("event", """
                    {"type":"key","code":97}""");
            leaveThePageFor(5_000);
            interpreter.run("do-events");

            assertThat(interpreter.display(interpreter.run("mold seen")))
                    .as("a person pressing a key in a browser reaches the same "
                            + "handler a person pressing one in a window reaches")
                    .isEqualTo("\"[key close]\"");
        }

        @Test
        @DisplayName("a type nobody serves is ignored rather than passed on")
        @Timeout(20)
        void anunknownKindIsIgnored() throws Exception {
            openThePageInABrowser();

            assertThat(post("event", """
                    {"type":"jump"}"""))
                    .as("%s", lastPostSaid)
                    .isEqualTo(204);
            assertThat(screen.acceptNextEvent()).isEmpty();
        }

        @Test
        @DisplayName("and nonsense is refused without raising, because a browser is anywhere")
        @Timeout(20)
        void nonsenseIsRefusedQuietly() throws Exception {
            assertThat(post("event", "not json at all")).isEqualTo(204);
            assertThat(post("event", "")).isEqualTo(204);
            assertThat(post("event", """
                    {"type":"measure","wide":"wide","high":[]}""")).isEqualTo(204);
        }
    }

    @Nested
    @DisplayName("reading what a browser posted")
    class TheReader {

        @Test
        @DisplayName("takes the fields of a flat object, text as text and a whole number as a number")
        void takesTheFields() {
            EventFields posted = new EventFields("""
                    {"type":"measure","wide":1024}""");

            assertThat(posted.text("type")).contains("measure");
            assertThat(posted.readWholeNumber("wide")).contains(1024);
        }

        @ParameterizedTest(name = "{0} holds no whole number")
        @ValueSource(strings = {
                """
                {"wide":"1024"}""",
                """
                {"wide":10.5}""",
                """
                {"wide":true}""",
                """
                {"wide":null}""",
                """
                {"wide":}""",
                """
                {"other":5}""",
        })
        @DisplayName("a whole number is digits as posted: quoted text, a fraction or anything else is not one")
        void acceptsOnlyDigitsAsAWholeNumber(String body) {
            assertThat(new EventFields(body).readWholeNumber("wide")).isEmpty();
        }

        @Test
        @DisplayName("and a number is not text, so an unquoted type is no type")
        void refusesTextAsANumber() {
            assertThat(new EventFields("""
                    {"type":5}""").text("type")).isEmpty();
        }

        @Test
        @DisplayName("and answers nothing for anything that is not one")
        void answersNothingForNonsense() {
            assertThat(new EventFields("").saysNothing()).isTrue();
            assertThat(new EventFields("hello").saysNothing()).isTrue();
            assertThat(new EventFields("[1,2]").saysNothing()).isTrue();
        }
    }
}
