package org.jebol.domain.cipher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.util.HexFormat;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesTest {

    private static final HexFormat HEX = HexFormat.of();

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "000102030405060708090a0b0c0d0e0f, 69c4e0d86a7b0430d8cdb78070b4c55a",
            "000102030405060708090a0b0c0d0e0f1011121314151617, dda97ca4864cdfe06eaf70a0ec0d7191",
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f, 8ea2b7ca516745bfeafc49904b496089"})
    @DisplayName("FIPS-197's own examples encipher to its answers and decipher back")
    void enciphersFipsExamples(String key, String enciphered) {
        byte[] plain = HEX.parseHex("00112233445566778899aabbccddeeff");

        assertThat(HEX.formatHex(Aes.keyWith(HEX.parseHex(key), false).encipher(plain)))
                .isEqualTo(enciphered);
        assertThat(Aes.keyWith(HEX.parseHex(key), true).encipher(HEX.parseHex(enciphered)))
                .isEqualTo(plain);
    }

    @ParameterizedTest(name = "a {0}-byte key")
    @ValueSource(ints = {16, 24, 32})
    @DisplayName("five hundred random keys and blocks give the JDK's answers both ways")
    void agreesWithTheJdk(int keyLength) throws Exception {
        Random random = new Random(keyLength);
        for (int round = 0; round < 500; round++) {
            byte[] key = new byte[keyLength];
            byte[] block = new byte[16];
            random.nextBytes(key);
            random.nextBytes(block);
            Cipher jdk = Cipher.getInstance("AES/ECB/NoPadding");
            jdk.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
            byte[] expected = jdk.doFinal(block);

            assertThat(Aes.keyWith(key, false).encipher(block)).isEqualTo(expected);
            assertThat(Aes.keyWith(key, true).encipher(expected)).isEqualTo(block);
        }
    }

    @Test
    @DisplayName("a key schedule serves block after block without changing")
    void keepsItsScheduleAcrossBlocks() {
        byte[] key = HEX.parseHex("2b7e151628aed2a6abf7158809cf4f3c");
        OneBlock enciphering = Aes.keyWith(key, false);
        byte[] first = HEX.parseHex("6bc1bee22e409f96e93d7e117393172a");

        byte[] once = enciphering.encipher(first);
        enciphering.encipher(HEX.parseHex("ae2d8a571e03ac9c9eb76fac45af8e51"));

        assertThat(enciphering.encipher(first)).isEqualTo(once);
        assertThat(HEX.formatHex(once)).isEqualTo("3ad77bb40d7a3660a89ecaf32466ef97");
    }

    @ParameterizedTest(name = "{0} bytes")
    @ValueSource(ints = {0, 15, 17, 31, 33})
    @DisplayName("a key of any other length is refused")
    void refusesOtherKeyLengths(int length) {
        assertThatThrownBy(() -> Aes.keyWith(new byte[length], false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
