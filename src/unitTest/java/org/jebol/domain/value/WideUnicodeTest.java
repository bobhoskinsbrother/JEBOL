package org.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class WideUnicodeTest {

    private static final long SEED = 20261214L;
    private static final int RANDOM_INPUTS = 4000;
    private static final int LONGEST_RANDOM_INPUT = 13;

    @ParameterizedTest(name = "{0} in {1}")
    @DisplayName("decodes as the JDK's strict decoder does, and refuses a lone surrogate in UTF-32 as R3 does")
    @CsvSource({
            "'', UTF-16BE", "'', UTF-16LE", "'', UTF-32BE", "'', UTF-32LE",
            "0061, UTF-16BE", "6100, UTF-16LE", "00000061, UTF-32BE", "61000000, UTF-32LE",
            "00, UTF-16BE", "006100, UTF-16BE", "000000, UTF-32BE", "0000006100, UTF-32BE",
            "D83DDE00, UTF-16BE", "3DD800DE, UTF-16LE", "D83D, UTF-16BE", "DE00, UTF-16BE",
            "D83D0061, UTF-16BE", "DE00D83D, UTF-16BE", "D83DD83DDE00, UTF-16BE",
            "0001F600, UTF-32BE", "00F60100, UTF-32LE", "0000D800, UTF-32BE", "00110000, UTF-32BE",
            "FFFFFFFF, UTF-32BE", "0010FFFF, UTF-32BE", "0000FEFF, UTF-32BE", "FEFF, UTF-16BE"
    })
    void decodesAsTheJdkDoes(String hex, String charset) {
        byte[] bytes = HexFormat.of().parseHex(hex);
        assertThat(decodeWithOwn(bytes, charset)).isEqualTo(decodeRefusingLoneSurrogates(bytes, charset));
    }

    @Test
    @DisplayName("agrees with the JDK on thousands of random inputs in all four forms, lone surrogates in UTF-32 apart")
    void agreesOnRandomInputs() {
        Random random = new Random(SEED);
        for (String charset : new String[] {"UTF-16BE", "UTF-16LE", "UTF-32BE", "UTF-32LE"}) {
            for (int input = 0; input < RANDOM_INPUTS; input++) {
                byte[] bytes = new byte[random.nextInt(LONGEST_RANDOM_INPUT)];
                random.nextBytes(bytes);
                if (charset.startsWith("UTF-32") && random.nextBoolean()) {
                    keepCodepointsSmall(bytes, charset.endsWith("BE"));
                }
                assertThat(decodeWithOwn(bytes, charset))
                        .as("%s of %s", charset, HexFormat.of().formatHex(bytes))
                        .isEqualTo(decodeRefusingLoneSurrogates(bytes, charset));
            }
        }
    }

    @Test
    @DisplayName("decodes only the slice it is given")
    void decodesOnlyTheSlice() {
        byte[] bytes = HexFormat.of().parseHex("FFFE610062006300");
        assertThat(WideUnicode.decode(bytes, 2, 6, 2, false)).contains("ab");
    }

    @Test
    @DisplayName("says where the first unit that is not text begins")
    void findsWhereTheTextStops() {
        assertThat(findInvalidUnit("00610062", 2)).isEqualTo(4);
        assertThat(findInvalidUnit("0061D83D0061", 2)).isEqualTo(2);
        assertThat(findInvalidUnit("0061D83DDE00DE00", 2)).isEqualTo(6);
        assertThat(findInvalidUnit("0061D83D", 2)).isEqualTo(2);
        assertThat(findInvalidUnit("00000061001100000000", 4)).isEqualTo(4);
        assertThat(findInvalidUnit("0000006100", 4)).isEqualTo(4);
    }

    private static int findInvalidUnit(String hex, int width) {
        byte[] bytes = HexFormat.of().parseHex(hex);
        return WideUnicode.findInvalidUnit(bytes, 0, bytes.length, width, true);
    }

    private static void keepCodepointsSmall(byte[] bytes, boolean bigEndian) {
        for (int unit = 0; unit + 4 <= bytes.length; unit += 4) {
            int highest = bigEndian ? unit : unit + 3;
            int next = bigEndian ? unit + 1 : unit + 2;
            bytes[highest] = 0;
            bytes[next] = (byte) (bytes[next] & 0x1F);
        }
    }

    private static Optional<String> decodeWithOwn(byte[] bytes, String charset) {
        return WideUnicode.decode(bytes, 0, bytes.length, charset.startsWith("UTF-32") ? 4 : 2,
                charset.endsWith("BE"));
    }

    private static Optional<String> decodeRefusingLoneSurrogates(byte[] bytes, String charset) {
        return decodeWithJdk(bytes, charset).filter(text -> text.codePoints()
                .noneMatch(codepoint -> codepoint >= Character.MIN_SURROGATE && codepoint <= Character.MAX_SURROGATE));
    }

    private static Optional<String> decodeWithJdk(byte[] bytes, String charset) {
        try {
            return Optional.of(Charset.forName(charset).newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString());
        } catch (CharacterCodingException refused) {
            return Optional.empty();
        }
    }
}
