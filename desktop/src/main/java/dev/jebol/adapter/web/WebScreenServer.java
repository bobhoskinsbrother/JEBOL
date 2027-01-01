package dev.jebol.adapter.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.jebol.adapter.host.CarriedFaces;
import dev.jebol.adapter.host.DrawingJson;
import dev.jebol.adapter.host.Java2DSurface;
import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.application.DefaultFont;
import dev.jebol.domain.host.PasswordInput;
import dev.jebol.domain.host.ColourScheme;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HistoryEntry;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.FontFamily;
import dev.jebol.domain.render.TextMeasurement;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;


public final class WebScreenServer implements PageViewer, PageRoundTrip, AutoCloseable {

    private static final AtomicInteger CONNECTIONS = new AtomicInteger();

    private static final String CARRIED_SCRIPTS = "/jebol-page/";

    private static final List<String> PAGE_SCRIPTS = List.of(
            "jebol-asks.js", "jebol-navigation.js", "jebol-paint.js",
            "jebol-screen.js", "jebol-input.js", "jebol-served-page.js");

    private static final int KEY_BYTES = 16;

    private final String root = "/" + makeKey() + "/";
    private final HistoryMessage history = new HistoryMessage();

    private static final byte[] BEAT = ":\n\n".getBytes(StandardCharsets.UTF_8);
    private static final long SECONDS_BETWEEN_BEATS = 1;

    private final HttpServer server;
    private final DefaultFont font;
    private final List<OutputStream> browserConnections = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService beating = Executors.newSingleThreadScheduledExecutor(
            work -> Thread.ofPlatform().daemon().name("browser-beat").unstarted(work));
    private final AtomicInteger asksMade = new AtomicInteger();
    private final Map<Integer, CompletableFuture<PageAnswer>> waitingForAnswers = new ConcurrentHashMap<>();
    private final CarriedFaces faces;
    private volatile OneSurfaceScreen screen;
    private volatile Runnable waitForBrowser = () -> { };
    private volatile String capturedFunctionKeys;
    private volatile boolean hasUnsavedWork;
    private volatile int width;
    private volatile int height;
    private volatile ColourScheme colourScheme = ColourScheme.LIGHT;

    private WebScreenServer(HttpServer server, DefaultFont font) {
        this.server = server;
        this.font = font;
        this.faces = new CarriedFaces(font);
    }

    /** Starts serving on a port, or on any free one when given zero. */
    public static WebScreenServer on(int port, FilePort files) throws IOException {
        HttpServer listening = HttpServer.create(new InetSocketAddress(findLoopbackAddress(), port), 0);
        WebScreenServer serving = new WebScreenServer(listening, DefaultFont.readFrom(files));
        listening.setExecutor(Executors.newCachedThreadPool(WebScreenServer::startDaemonConnection));
        listening.createContext("/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(404, -1);
            }
        });
        String root = serving.root;
        listening.createContext(root, serving::servePage);
        listening.createContext(root + "paint", serving::openPaintStreamThatBrowserCloses);
        listening.createContext(root + "event", serving::receiveEvent);
        listening.createContext(root + "NotoSans-Regular.ttf",
                exchange -> serving.serveFont(exchange, FontFamily.PROPORTIONAL));
        listening.createContext(root + "NotoSansMono-Regular.ttf",
                exchange -> serving.serveFont(exchange, FontFamily.FIXED_WIDTH));
        for (String script : PAGE_SCRIPTS) {
            listening.createContext(root + script,
                    exchange -> serving.serveCarriedScript(exchange, CARRIED_SCRIPTS + script));
        }
        listening.start();
        serving.beating.scheduleWithFixedDelay(() -> serving.writeToRegisteredBrowsers(BEAT),
                SECONDS_BETWEEN_BEATS, SECONDS_BETWEEN_BEATS, TimeUnit.SECONDS);
        return serving;
    }

    private static String makeKey() {
        byte[] random = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(random);
        return HexFormat.of().formatHex(random);
    }

    private static InetAddress findLoopbackAddress() {
        return InetAddress.getLoopbackAddress();
    }

    private static Thread startDaemonConnection(Runnable work) {
        Thread serving = new Thread(work, "browser-connection-" + CONNECTIONS.incrementAndGet());
        serving.setDaemon(true);
        return serving;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public String address() {
        return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + port() + root;
    }

    public void reportTo(OneSurfaceScreen given) {
        if (width > 0 && height > 0) {
            given.reportColourScheme(colourScheme);
            given.measure(width, height);
        }
        this.screen = given;
    }

    public void stopAsking() {
        waitingForAnswers.values().forEach(waiting -> waiting.complete(new PageAnswer("""
                {"answer":"refused","why":"the script was stopped"}""")));
    }

    @Override
    public boolean isConnected() {
        return !browserConnections.isEmpty();
    }

    @Override
    public boolean awaitConnection() {
        if (!isConnected()) {
            waitForBrowser.run();
        }
        return isConnected();
    }

    void waitForBrowserWith(Runnable waiting) {
        waitForBrowser = waiting;
    }

    @Override
    public TextMeasurement textMeasurement(DefaultFont carried) {
        return carried.measurement();
    }

    @Override
    public void paint(List<DrawingCommand> painting) {
        dispatchToRegisteredBrowsers("paint", DrawingJson.write(painting, width, height));
    }

    @Override
    public Optional<ImagePort.Pixels> paintOffscreen(List<DrawingCommand> painting, int wide, int high) {
        return Optional.of(Java2DSurface.paintOnWhite(painting, wide, high, faces));
    }

    @Override
    public PageAnswer ask(PageAsk asked) {
        if (!isConnected()) {
            return new PageAnswer("""
                    {"answer":"refused","why":"no browser is attached to answer"}""");
        }
        int number = asksMade.incrementAndGet();
        CompletableFuture<PageAnswer> answered = new CompletableFuture<>();
        waitingForAnswers.put(number, answered);
        dispatchToRegisteredBrowsers("ask", asked.writeNumbered(number));
        try {
            return answered.join();
        } finally {
            waitingForAnswers.remove(number);
        }
    }

    @Override
    public void takeTyping(String heading) {
        dispatchToRegisteredBrowsers("typing", TypingMessage.takeTyping(heading).write());
    }

    @Override
    public void takePassword(PasswordInput input) {
        dispatchToRegisteredBrowsers("typing", TypingMessage.takePassword(input).write());
    }

    @Override
    public void movePassword(PasswordInput input) {
        dispatchToRegisteredBrowsers("typing", TypingMessage.movePassword(input).write());
    }

    @Override
    public void releaseTyping() {
        dispatchToRegisteredBrowsers("typing", TypingMessage.releaseTyping().write());
    }

    @Override
    public void useCursor(String message) {
        dispatchToRegisteredBrowsers("cursor", message);
    }

    @Override
    public void captureFunctionKeys(List<String> keys) {
        String message = new FunctionKeysMessage(keys).write();
        capturedFunctionKeys = keys.isEmpty() ? null : message;
        dispatchToRegisteredBrowsers("function-keys", message);
    }

    @Override
    public void close() {
        beating.shutdownNow();
        server.stop(0);
        browserConnections.clear();
    }

    @Override
    public void changeHistory(String move, HistoryEntry entry) {
        dispatchToRegisteredBrowsers("navigate", history.navigate(move, entry));
    }

    @Override
    public void guardLeaving(boolean unsavedWork) {
        hasUnsavedWork = unsavedWork;
        dispatchToRegisteredBrowsers("guard", history.guard(unsavedWork));
    }

    @Override
    public void showTitle(String title) {
        dispatchToRegisteredBrowsers("title", history.title(title));
    }

    private void serveCarriedScript(HttpExchange exchange, String carriedAt) throws IOException {
        byte[] script;
        try (InputStream carried = Objects.requireNonNull(
                WebScreenServer.class.getResourceAsStream(carriedAt), "the jar carries " + carriedAt)) {
            script = carried.readAllBytes();
        }
        exchange.getResponseHeaders().add("Content-Type", "text/javascript; charset=utf-8");
        exchange.sendResponseHeaders(200, script.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(script);
        }
    }

    private void servePage(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().equals(root)) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        byte[] page = WebScreenPage.HTML.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
        exchange.sendResponseHeaders(200, page.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(page);
        }
    }

    private void serveFont(HttpExchange exchange, FontFamily family) throws IOException {
        byte[] written = font.readFontBytes(family);
        exchange.getResponseHeaders().add("Content-Type", "font/ttf");
        exchange.sendResponseHeaders(200, written.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(written);
        }
    }

    private void openPaintStreamThatBrowserCloses(HttpExchange exchange)
            throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().add("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        OutputStream stream = exchange.getResponseBody();
        try {
            synchronized (stream) {
                browserConnections.add(stream);
                stream.write(": listening\n\n".getBytes(StandardCharsets.UTF_8));
                String keys = capturedFunctionKeys;
                if (keys != null) {
                    stream.write(eventBytes("function-keys", keys));
                }
                if (hasUnsavedWork) {
                    stream.write(eventBytes("guard", history.guard(true)));
                }
                stream.flush();
            }
            Optional.ofNullable(screen).ifPresent(OneSurfaceScreen::pageArrived);
        } catch (IOException wentAway) {
            browserConnections.remove(stream);
            throw wentAway;
        }
    }

    private void dispatchToRegisteredBrowsers(String event, String payload) {
        writeToRegisteredBrowsers(eventBytes(event, payload));
    }

    private void writeToRegisteredBrowsers(byte[] message) {
        for (OutputStream stream : browserConnections) {
            try {
                synchronized (stream) {
                    stream.write(message);
                    stream.flush();
                }
            } catch (IOException wentAway) {
                browserConnections.remove(stream);
            }
        }
    }

    private static byte[] eventBytes(String event, String payload) {
        return ("event: " + event + "\ndata: " + payload + "\n\n").getBytes(StandardCharsets.UTF_8);
    }

    private void receiveEvent(HttpExchange exchange) throws IOException {
        dispatch(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        exchange.sendResponseHeaders(204, -1);
        exchange.close();
    }

    private void dispatch(String posted) {
        PageEvent pageEvent = new PageEvent(posted);
        if (pageEvent.isAnswer()) {
            PageAnswer answer = new PageAnswer(posted);
            answer.answering().map(waitingForAnswers::get).ifPresent(waiting -> waiting.complete(answer));
            return;
        }
        if (screen == null) {
            return;
        }
        if (pageEvent.isArrival() || pageEvent.isMove()) {
            pageEvent.reportHistory(screen.navigation());
            return;
        }
        if (pageEvent.isMeasurement()) {
            if (pageEvent.isWholeMeasurement()) {
                width = pageEvent.width();
                height = pageEvent.height();
                colourScheme = pageEvent.readColourScheme();
                screen.reportColourScheme(colourScheme);
                screen.measure(width, height);
            }
            return;
        }
        if (pageEvent.isKeyboardMeasurement()) {
            screen.measureKeyboard(pageEvent.height());
            return;
        }
        if (pageEvent.isPointer()) {
            pageEvent.readPointer().ifPresent(screen::reportPointer);
            return;
        }
        pageEvent.asEvent().ifPresent(kind -> {
            if (kind == ScreenEventType.CLOSE) {
                screen.pageLeft();
            } else {
                pageEvent.readDetails(kind).ifPresent(detail -> screen.report(kind, detail));
            }
        });
    }
}
