package org.jebol.adapter.web;

import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.json.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class ChromesDevToolsSocket implements AutoCloseable {

    private static final Json JSON = new Json();
    private static final long ANSWER_SECONDS = 30;

    private final WebSocket socket;
    private final AtomicInteger lastId = new AtomicInteger();
    private final Map<Integer, CompletableFuture<Map<String, Object>>> unanswered = new ConcurrentHashMap<>();
    private final Map<String, Consumer<Map<String, Object>>> listeners = new ConcurrentHashMap<>();

    private ChromesDevToolsSocket(WebSocket socket) {
        this.socket = socket;
    }

    static ChromesDevToolsSocket openOn(ChromeDriver chrome) {
        String tab = chrome.getWindowHandle();
        return openOnTarget(chrome, target -> tab.equals(target.get("id")), "tab " + tab);
    }

    static ChromesDevToolsSocket openOnServiceWorker(ChromeDriver chrome, String scriptAddress) {
        return openOnTarget(chrome, target -> "service_worker".equals(target.get("type"))
                && scriptAddress.equals(target.get("url")), "service worker " + scriptAddress);
    }

    @SuppressWarnings("unchecked")
    private static ChromesDevToolsSocket openOnTarget(ChromeDriver chrome, Predicate<Map<String, Object>> wanted,
                                                      String described) {
        Map<String, Object> options = (Map<String, Object>) chrome.getCapabilities().getCapability("goog:chromeOptions");
        String debugger = String.valueOf(options.get("debuggerAddress"));
        HttpClient client = HttpClient.newHttpClient();
        try {
            String listed = client.send(HttpRequest.newBuilder(URI.create("http://" + debugger + "/json/list")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            List<Map<String, Object>> targets = JSON.toType(listed, Json.LIST_OF_MAPS_TYPE);
            String address = targets.stream()
                    .filter(wanted)
                    .map(target -> String.valueOf(target.get("webSocketDebuggerUrl")))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Chrome lists no " + described + " among " + targets));
            Receiver receiver = new Receiver();
            ChromesDevToolsSocket opened = new ChromesDevToolsSocket(
                    client.newWebSocketBuilder().buildAsync(URI.create(address), receiver).get(ANSWER_SECONDS, TimeUnit.SECONDS));
            receiver.socket = opened;
            return opened;
        } catch (IOException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException unreached) {
            throw new IllegalStateException("Chrome's DevTools could not be reached at " + debugger, unreached);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    void listen(String event, Consumer<Map<String, Object>> listener) {
        listeners.put(event, listener);
    }

    Map<String, Object> send(String method, Map<String, Object> params) {
        int id = lastId.incrementAndGet();
        CompletableFuture<Map<String, Object>> answer = new CompletableFuture<>();
        unanswered.put(id, answer);
        socket.sendText(JSON.toJson(Map.of("id", id, "method", method, "params", params)), true).join();
        try {
            Map<String, Object> answered = answer.get(ANSWER_SECONDS, TimeUnit.SECONDS);
            if (answered.containsKey("error")) {
                throw new IllegalStateException(method + " was refused: " + answered.get("error"));
            }
            return answered;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException unanswering) {
            throw new IllegalStateException(method + " was not answered", unanswering);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    @SuppressWarnings("unchecked")
    private void take(String text) {
        Map<String, Object> said = JSON.toType(text, Json.MAP_TYPE);
        Object id = said.get("id");
        if (id instanceof Number number) {
            CompletableFuture<Map<String, Object>> waiting = unanswered.remove(number.intValue());
            if (waiting != null) {
                waiting.complete(said);
            }
            return;
        }
        Consumer<Map<String, Object>> listener = listeners.get(String.valueOf(said.get("method")));
        if (listener != null) {
            listener.accept((Map<String, Object>) said.get("params"));
        }
    }

    @Override
    public void close() {
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "").join();
    }

    private static final class Receiver implements WebSocket.Listener {

        private final StringBuilder unfinished = new StringBuilder();
        private volatile ChromesDevToolsSocket socket;

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            unfinished.append(data);
            if (last) {
                String whole = unfinished.toString();
                unfinished.setLength(0);
                socket.take(whole);
            }
            webSocket.request(1);
            return null;
        }
    }
}
