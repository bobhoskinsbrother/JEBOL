package dev.jebol.domain.eval.compression.zstd;

import dev.jebol.domain.eval.CompressionRefused;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AZstdFrameIsHeldToWhatItStatesTest {

    private static final String THREE_LETTERS_THEN_AN_EMPTY_LAST_BLOCK = "180000" + "616263" + "010000";
    private static final String STATING_THREE = "28b52ffd2003";
    private static final String STATING_FIVE = "28b52ffd2005";
    private static final String ONE_KB_BLOCKS_STATING_1000 = "28b52ffd4000e802";
    private static final String ONE_KB_BLOCKS_STATING_2000 = "28b52ffd4000d006";
    private static final String A_THOUSAND_LETTERS = "431f0041";
    private static final String TWO_THOUSAND_LETTERS = "833e0041";

    private static String decode(String frame, int most) {
        byte[] source = HexFormat.of().parseHex(frame);
        ZstdDecompressionStream stream = new ZstdDecompressionStream();
        ZstdStreamBuffer output = new ZstdStreamBuffer(new byte[4096], 4096, 0);
        int read = 0;
        try {
            while (read < source.length) {
                int size = Math.min(most, source.length - read);
                ZstdStreamBuffer input = new ZstdStreamBuffer(
                        Arrays.copyOfRange(source, read, read + size), size, 0);
                stream.decompress(output, input);
                read += input.position;
            }
            return output.position + " bytes";
        } catch (ZstdFailure refused) {
            return refused.error().name();
        }
    }

    @Test
    @DisplayName("a frame that ends in an empty block is refused when it held less than it says, whole or byte by byte")
    void refusesShortFrame() {
        assertThat(decode(STATING_FIVE + THREE_LETTERS_THEN_AN_EMPTY_LAST_BLOCK, 100))
                .isEqualTo("CORRUPTION_DETECTED");
        assertThat(decode(STATING_FIVE + THREE_LETTERS_THEN_AN_EMPTY_LAST_BLOCK, 1))
                .isEqualTo("CORRUPTION_DETECTED");
    }

    @Test
    @DisplayName("and is read when it held as much")
    void readsWholeFrame() {
        assertThat(decode(STATING_THREE + THREE_LETTERS_THEN_AN_EMPTY_LAST_BLOCK, 100)).isEqualTo("3 bytes");
        assertThat(decode(STATING_THREE + THREE_LETTERS_THEN_AN_EMPTY_LAST_BLOCK, 1)).isEqualTo("3 bytes");
    }

    @Test
    @DisplayName("a block larger than the frame's window is refused, whole or byte by byte")
    void refusesOversizedBlock() {
        assertThat(decode(ONE_KB_BLOCKS_STATING_2000 + TWO_THOUSAND_LETTERS, 100)).isEqualTo("CORRUPTION_DETECTED");
        assertThat(decode(ONE_KB_BLOCKS_STATING_2000 + TWO_THOUSAND_LETTERS, 1)).isEqualTo("CORRUPTION_DETECTED");
    }

    @Test
    @DisplayName("a match that reaches past the window is refused, and shows nothing of what was unpacked before")
    void showsNothingOfEarlierData() {
        byte[] secret = ("the-key-is-9f3b7c1e5a" + "x".repeat(2000)).getBytes(StandardCharsets.US_ASCII);
        byte[] reachingPastTheWindow = HexFormat.of().parseHex("28b52ffd0000"
                + "02200041".repeat(3)
                + "4d0000" + "085a" + "0154010b0c" + "030c");
        ZstdOneShot shared = new ZstdOneShot();

        assertThat(shared.decompress(ZstdOneShot.compress(secret, 3), secret.length)).isEqualTo(secret);
        assertThatThrownBy(() -> {
            byte[] shown = shared.decompress(reachingPastTheWindow, 5000);
            throw new AssertionError(new String(shown, 3072, shown.length - 3072, StandardCharsets.US_ASCII));
        }).isInstanceOf(CompressionRefused.class);
    }

    @Test
    @DisplayName("and one that fits is read")
    void readsBlockThatFits() {
        assertThat(decode(ONE_KB_BLOCKS_STATING_1000 + A_THOUSAND_LETTERS, 100)).isEqualTo("1000 bytes");
        assertThat(decode(ONE_KB_BLOCKS_STATING_1000 + A_THOUSAND_LETTERS, 1)).isEqualTo("1000 bytes");
    }
}
