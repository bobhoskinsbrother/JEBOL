package dev.jebol.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(60)
class TheServiceTalksToItsClientsTest implements WebSocket.Listener {

    @TempDir
    Path scratch;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<String> received = new CopyOnWriteArrayList<>();
    private final List<String> ended = new CopyOnWriteArrayList<>();
    private final StringBuilder partial = new StringBuilder();
    private TheDevtoolsApp app;
    private String address;
    private WebSocket socket;

    @BeforeEach
    void startListening() {
        app = TheDevtoolsApp.copiedInto(scratch).load("service.reb");
        address = "ws://127.0.0.1:" + app.answerTo("""
                service-socket/listen "OwnerKey" "ViewerKey"
                """) + "/";
    }

    @AfterEach
    void close() {
        if (socket != null) {
            socket.abort();
        }
        if (address != null) {
            app.answerTo("service-socket/close-listener");
        }
        http.shutdownNow();
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        partial.append(data);
        if (last) {
            received.add(partial.toString());
            partial.setLength(0);
        }
        return WebSocket.Listener.super.onText(webSocket, data, last);
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        ended.add(error.toString());
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int code, String reason) {
        ended.add(code + " " + reason);
        return WebSocket.Listener.super.onClose(webSocket, code, reason);
    }

    @Test
    @DisplayName("the version comes first, each event has its own frame, and the owner can stop the service")
    void greetsTheOwner() {
        connect("OwnerKey");
        assertThat(received.getFirst()).startsWith("[service-version release ");
        assertThat(received.subList(1, 4)).containsExactly("[permissions all]", "[recent-apps []]", "[current-app none]");
        socket.sendText("[1 stop-service]", true).join();
        pumpUntil(() -> received.size() >= 6);
        assertThat(received.subList(4, 6)).containsExactly("[1 succeeded]", "[service-stopped reason \"stop-service was requested\"]");
    }

    @Test
    @DisplayName("an LLM's fragmented request is checked once and cannot stop the service")
    void checksTheWholeRequest() {
        connect("ViewerKey");
        socket.sendText("[42 stop-", false).join();
        socket.sendText("service]", true).join();
        pumpUntil(() -> received.size() >= 5);
        assertThat(received.get(4)).isEqualTo("[42 failed reason \"stop-service requires owner permission\"]");
        assertThat(app.answerTo("service/stopped?")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("the LLM key opens only an explicitly allowed app and never gives owner access")
    void requiresAnExplicitChoice() throws Exception {
        Path folder = Files.createDirectory(scratch.resolve("notes"));
        Files.writeString(folder.resolve("app.reb"), "title: {Notes}");
        Files.writeString(folder.resolve("main.reb"), "secret");
        connect("ViewerKey");
        socket.sendText("[1 open-app %notes/]", true).join();
        pumpUntil(() -> received.size() > 4);
        assertThat(received.get(4)).startsWith("[1 failed reason ");
        assertThat(received.get(1)).isEqualTo("[permissions []]");
        Files.createDirectory(folder.resolve(".jebol"));
        Files.writeString(folder.resolve(".jebol/ai.json"), """
                {"on":true,"allowed":["run","owner"]}
                """);
        socket.sendText("[2 open-app %notes/]", true).join();
        pumpUntil(() -> received.contains("[2 succeeded]"));
        assertThat(received).contains("[permissions [run]]");
        socket.sendText("[3 stop-service]", true).join();
        pumpUntil(() -> received.getLast().startsWith("[3 "));
        assertThat(received.getLast()).startsWith("[3 failed reason ");
        Files.delete(folder.resolve(".jebol/ai.json"));
        socket.sendText("[4 read-file %main.reb]", true).join();
        pumpUntil(() -> received.stream().anyMatch(line -> line.startsWith("[4 ")));
        assertThat(received).noneMatch(line -> line.contains("secret"));
    }

    @Test
    @DisplayName("a wrong key, a change of case and a foreign web page are refused before upgrading")
    void refusesBeforeTheHandshake() {
        refuse(http.newWebSocketBuilder(), "wrong");
        refuse(http.newWebSocketBuilder(), "ownerkey");
        refuse(http.newWebSocketBuilder().header("Origin", "https://example.org"), "OwnerKey");
        assertThat(app.answerTo("length? service/clients")).isEqualTo("0");
        assertThat(received).isEmpty();
    }

    @Test
    @DisplayName("a trusted browser origin is accepted with the owner key and refused with the LLM key")
    void acceptsAnOwnerFromATrustedBrowser() {
        app.answerTo("""
                service-socket/browser-origins: ["https://workbench.example.org"]
                """);
        refuse(http.newWebSocketBuilder().header("Origin", "https://workbench.example.org"), "ViewerKey");
        refuse(http.newWebSocketBuilder().header("Origin", "https://workbench.example.org"), "wrong");
        connect(http.newWebSocketBuilder().header("Origin", "https://workbench.example.org"), "OwnerKey");
        assertThat(received).contains("[permissions all]");
        socket.sendText("[11 list-dir %./]", true).join();
        pumpUntil(() -> received.stream().anyMatch(line -> line.startsWith("[11 ")));
        assertThat(received).anyMatch(line -> line.startsWith("[11 succeeded "));
    }

    @Test
    @DisplayName("a failed upgrade never puts the service key in the access log")
    void keepsKeysOutOfLogs() throws Exception {
        app.answerTo("service-socket/server/extra/config/log-access: %traffic.txt");
        refuse(http.newWebSocketBuilder().header("Origin", "https://example.org"), "OwnerKey");
        Path log = scratch.resolve("traffic.txt");
        pumpUntil(() -> Files.exists(log));
        assertThat(Files.readString(log)).contains("403").doesNotContain("OwnerKey");
    }

    @Test
    @DisplayName("the message limit counts every fragment together and an oversized request cannot run")
    void limitsTheEntireMessage() {
        connect("OwnerKey");
        app.answerTo("service-socket/limit: 12");
        socket.sendText("[1 stop-", false).join();
        socket.sendText("service]", true).join();
        pumpUntil(() -> socket.isInputClosed() || received.size() > 4);
        assertThat(app.answerTo("service/stopped?")).isEqualTo("#(false)");
        assertThat(received).noneMatch(line -> line.contains("succeeded"));
    }

    private void connect(String key) {
        connect(http.newWebSocketBuilder(), key);
    }

    private void connect(WebSocket.Builder client, String key) {
        CompletableFuture<WebSocket> opening = client.buildAsync(URI.create(address + key), this);
        pumpUntil(opening::isDone);
        socket = opening.join();
        pumpUntil(() -> received.size() >= 4);
    }

    private void refuse(WebSocket.Builder builder, String key) {
        CompletableFuture<WebSocket> opening = builder.buildAsync(URI.create(address + key), this);
        pumpUntil(opening::isDone);
        assertThatThrownBy(opening::join).hasCauseInstanceOf(WebSocketHandshakeException.class);
    }

    private void pumpUntil(BooleanSupplier ready) {
        long deadline = System.nanoTime() + Duration.ofSeconds(8).toNanos();
        while (!ready.getAsBoolean() && System.nanoTime() < deadline) {
            app.answerTo("service-socket/take-turn");
        }
        assertThat(ready.getAsBoolean())
                .as(() -> "messages received " + received + ", connection ended " + ended + ", service " + describeService())
                .isTrue();
    }

    private String describeService() {
        return app.answerTo("""
                reduce [
                    'stopped service/stopped?
                    'last-error attempt [form system/state/last-error]
                    'peers collect [
                        foreach peer service-socket/peers [
                            keep/only reduce [open? peer/port peer/incoming peer/port/data]
                        ]
                    ]
                ]
                """);
    }
}
