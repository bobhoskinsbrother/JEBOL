package dev.jebol.domain.eval.ports;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AWebAddressIsReadAsABrowserReadsItTest {

    private static String read(String url) {
        return WebAddress.asTcpAddress(url).text();
    }

    @Test
    @DisplayName("spaces and control characters are passed over, wherever they stand in the address")
    void passesOverControlCharacters() {
        assertThat(read("ht\ttp:/\n/exa mple\u0000.te\u007Fst\u001F/path")).isEqualTo("tcp://example.test:80");
    }

    @Test
    @DisplayName("a letter beyond them is kept")
    void keepsOtherLetters() {
        assertThat(read("https://b!~\u0080é.test")).isEqualTo("tcp://b!~\u0080é.test:443");
    }

    @Test
    @DisplayName("a name before an at sign is not the server, and a backslash is a slash")
    void findsServer() {
        assertThat(read("https:\\\\allowed.test@Other.test:9\\x")).isEqualTo("tcp://other.test:9");
    }
}
