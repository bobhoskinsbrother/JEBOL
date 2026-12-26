package dev.jebol.optional.ciphers;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.util.HexFormat;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DesTest {

    private static final HexFormat HEX = HexFormat.of();

    @Test
    @DisplayName("the classic worked example enciphers to its answer and deciphers back")
    void enciphersWorkedExample() {
        byte[] key = HEX.parseHex("133457799bbcdff1");
        byte[] plain = HEX.parseHex("0123456789abcdef");

        assertThat(HEX.formatHex(Des.keyWith(key, false).encipher(plain))).isEqualTo("85e813540f0ab405");
        assertThat(Des.keyWith(key, true).encipher(HEX.parseHex("85e813540f0ab405"))).isEqualTo(plain);
    }

    @Test
    @DisplayName("five hundred random keys and blocks give the JDK's DES both ways")
    void agreesWithTheJdksDes() throws Exception {
        Random random = new Random(8);
        for (int round = 0; round < 500; round++) {
            byte[] key = new byte[8];
            byte[] block = new byte[8];
            random.nextBytes(key);
            random.nextBytes(block);
            byte[] expected = jdk("DES", key, block);

            assertThat(Des.keyWith(key, false).encipher(block)).isEqualTo(expected);
            assertThat(Des.keyWith(key, true).encipher(expected)).isEqualTo(block);
        }
    }

    @Test
    @DisplayName("five hundred random keys and blocks give the JDK's triple DES both ways")
    void agreesWithTheJdksTripleDes() throws Exception {
        Random random = new Random(24);
        for (int round = 0; round < 500; round++) {
            byte[] key = new byte[24];
            byte[] block = new byte[8];
            random.nextBytes(key);
            random.nextBytes(block);
            byte[] expected = jdk("DESede", key, block);

            assertThat(Des.tripleKeyWith(key, false).encipher(block)).isEqualTo(expected);
            assertThat(Des.tripleKeyWith(key, true).encipher(expected)).isEqualTo(block);
        }
    }

    @Test
    @DisplayName("the parity bit of each key byte is ignored, as DES ignores it")
    void ignoresParityBits() {
        byte[] block = HEX.parseHex("0123456789abcdef");

        assertThat(Des.keyWith(HEX.parseHex("133457799bbcdff1"), false).encipher(block))
                .isEqualTo(Des.keyWith(HEX.parseHex("123456789abcdef0"), false).encipher(block));
    }

    @ParameterizedTest(name = "{0} bytes")
    @ValueSource(ints = {0, 7, 9, 16})
    @DisplayName("a single key of any length but eight is refused")
    void refusesOtherSingleKeyLengths(int length) {
        assertThatThrownBy(() -> Des.keyWith(new byte[length], false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "{0} bytes")
    @ValueSource(ints = {0, 8, 16, 23, 25})
    @DisplayName("a triple key of any length but twenty-four is refused")
    void refusesOtherTripleKeyLengths(int length) {
        assertThatThrownBy(() -> Des.tripleKeyWith(new byte[length], false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] jdk(String algorithm, byte[] key, byte[] block) throws Exception {
        Cipher cipher = Cipher.getInstance(algorithm + "/ECB/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, algorithm));
        return cipher.doFinal(block);
    }
}
