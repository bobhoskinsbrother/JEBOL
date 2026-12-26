package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AStalledDownloadHoldsNoOtherUpTest {

    private static final int MORE_THAN_A_SOCKET_HOLDS = 64 * 1024 * 1024;

    @Test
    @DisplayName("the server a page is tested on answers while a download it sends is not being read, and names that download")
    void answersBesideAStalledDownload() throws Exception {
        try (ShippedRunner runner = new ShippedRunner()
                .servingFile("/large", new byte[MORE_THAN_A_SOCKET_HOLDS], "application/octet-stream");
             Socket stalled = new Socket("127.0.0.1", URI.create(runner.origin()).getPort());
             HttpClient client = HttpClient.newHttpClient()) {
            stalled.getOutputStream().write("GET /large HTTP/1.1\r\nHost: jebol\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            assertThat(stalled.getInputStream().read()).isEqualTo('H');

            HttpResponse<String> answered = client.send(HttpRequest.newBuilder(URI.create(runner.origin() + "/app.json"))
                    .timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString());

            assertThat(answered.statusCode()).isEqualTo(200);
            assertThat(runner.describeRequests()).endsWith("still waiting for an answer: [/large]");
        }
    }
}
