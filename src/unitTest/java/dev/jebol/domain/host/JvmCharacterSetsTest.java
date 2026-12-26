package dev.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class JvmCharacterSetsTest {

    private final JvmCharacterSets characterSets = new JvmCharacterSets();

    private static byte[] octets(String hex) {
        return HexFormat.of().parseHex(hex);
    }

    @Test
    @DisplayName("has the character sets the JDK has, and not a name nobody uses")
    void hasWhatTheJdkHas() {
        assertThat(characterSets.has("ISO-8859-2")).isTrue();
        assertThat(characterSets.has("UTF-32BE")).isTrue();
        assertThat(characterSets.has("X-NOBODYS")).isFalse();
        assertThat(characterSets.has("")).isFalse();
    }

    @Test
    @DisplayName("decodes ISO 8859-2")
    void decodesLatin2() {
        assertThat(characterSets.decode(octets("50F869686CE1736974"), "ISO-8859-2")).isEqualTo("Přihlásit");
    }

    @Test
    @DisplayName("UTF-32 named with its byte order keeps a leading mark, as iconv does")
    void utf32KeepsALeadingMark() {
        assertThat(characterSets.decode(octets("0000FEFF00000061"), "UTF-32BE")).isEqualTo("﻿a");
        assertThat(characterSets.decode(octets("FFFE000061000000"), "UTF-32LE")).isEqualTo("﻿a");
    }

    @Test
    @DisplayName("encodes UTF-16 little endian")
    void encodesUtf16LittleEndian() {
        assertThat(characterSets.encode("š", "UTF-16LE")).isEqualTo(octets("6101"));
    }
}
