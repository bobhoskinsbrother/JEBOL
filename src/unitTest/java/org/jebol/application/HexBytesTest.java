package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HexBytesTest {

    @Test
    @DisplayName("the shared test fixtures read and write every byte as the JDK does, in either case")
    void agreesWithTheJdk() {
        byte[] all = new byte[256];
        for (int i = 0; i < all.length; i++) {
            all[i] = (byte) i;
        }
        String lower = HexFormat.of().formatHex(all);
        String upper = HexFormat.of().withUpperCase().formatHex(all);

        assertThat(HexBytes.lower(all)).isEqualTo(lower);
        assertThat(HexBytes.upper(all)).isEqualTo(upper);
        assertThat(HexBytes.parse(lower)).isEqualTo(all);
        assertThat(HexBytes.parse(upper)).isEqualTo(all);
    }

    @Test
    @DisplayName("a fixture with half a byte or a bad digit is rejected")
    void refusesInvalidDigits() {
        assertThatThrownBy(() -> HexBytes.parse("123")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HexBytes.parse("0x")).isInstanceOf(IllegalArgumentException.class);
    }
}
