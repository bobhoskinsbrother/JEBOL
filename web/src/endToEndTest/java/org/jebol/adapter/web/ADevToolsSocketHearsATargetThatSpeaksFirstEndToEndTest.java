package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ADevToolsSocketHearsATargetThatSpeaksFirstEndToEndTest {

    private static final int CONNECTIONS = 300;

    @Test
    @DisplayName("a message the target sends with its handshake, as Chrome does for a service worker, leaves the socket open for what is asked next")
    void aTargetThatSpeaksFirstIsStillAnswered() throws IOException {
        for (int connection = 0; connection < CONNECTIONS; connection++) {
            try (ADevToolsTargetThatSpeaksFirst target = new ADevToolsTargetThatSpeaksFirst();
                 ChromesDevToolsSocket devTools = ChromesDevToolsSocket.connectedTo(target.address())) {
                assertThat(devTools.send("Runtime.enable", Map.of()))
                        .as("connection %d", connection)
                        .containsKey("result");
            }
        }
    }
}
