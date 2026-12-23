package org.jebol.extension.postgres;

import org.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class APasswordIsNotSentInTheClearTest {

    private static final String ASKS_FOR_CLEAR_PASSWORD = "R\0\0\0\b\0\0\0\3";

    private final ACannedPeer peer = new ACannedPeer();

    private final AnInterpreterForPostgres script = AnInterpreterForPostgres.reaching(peer);

    private String openAt(String hostAndOptions) {
        return script.failureOf("p/open postgres://ann:secretpw@" + hostAndOptions);
    }

    private String everythingSent() {
        return String.join("", peer.whatItWasSent());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "db.example/shop?connect-timeout=3",
            "db.example/shop?connect-timeout=3&sslmode=disable",
            "127.0.0.1.evil.example/shop?connect-timeout=3",
    })
    @DisplayName("a server that asks for it over a connection with no TLS does not get it")
    void withholdsPassword(String hostAndOptions) {
        peer.willReply(ASKS_FOR_CLEAR_PASSWORD);

        assertThat(openAt(hostAndOptions)).contains("[POSTGRES] 08004").contains("auth=cleartext");
        assertThat(everythingSent()).contains("ann").doesNotContain("secretpw");
    }

    @Test
    @DisplayName("nor does one that sslmode=prefer found to have no TLS")
    void withholdsPasswordAfterPreferring() {
        peer.willReply("N").willReply(ASKS_FOR_CLEAR_PASSWORD).willReply(ASKS_FOR_CLEAR_PASSWORD);

        assertThat(openAt("db.example/shop?connect-timeout=3&sslmode=prefer")).contains("[POSTGRES] 08004");
        assertThat(everythingSent()).doesNotContain("secretpw");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "db.example/shop?connect-timeout=3&auth=cleartext",
            "localhost/shop?connect-timeout=3",
            "127.0.0.1/shop?connect-timeout=3",
    })
    @DisplayName("unless the address allows it by name, or the server is on this machine")
    void sendsPasswordWhenAllowed(String hostAndOptions) {
        peer.willReply(ASKS_FOR_CLEAR_PASSWORD).closingOnceAllIsSaid();

        openAt(hostAndOptions);

        assertThat(everythingSent()).contains("secretpw");
    }
}
