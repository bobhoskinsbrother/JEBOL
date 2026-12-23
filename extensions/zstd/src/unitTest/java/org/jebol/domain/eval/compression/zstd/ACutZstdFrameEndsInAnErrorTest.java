package org.jebol.domain.eval.compression.zstd;

import org.jebol.domain.eval.CompressionRefused;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ACutZstdFrameEndsInAnErrorTest {

    private static final long NO_LIMIT = 0xFFFFFFFFL;

    private static byte[] writeText(int length) {
        return "some text and then some more ".repeat(length / 29 + 1).substring(0, length)
                .getBytes(StandardCharsets.US_ASCII);
    }

    @ParameterizedTest(name = "{0} bytes of text")
    @ValueSource(ints = {1, 300, 70_000})
    @DisplayName("cut anywhere, its header included, a frame is refused and never waited for")
    void refusesEveryCut(int length) {
        byte[] whole = ZstdOneShot.compress(writeText(length), 3);
        for (int cut = 1; cut < whole.length; cut++) {
            byte[] input = Arrays.copyOf(whole, cut);
            assertThatThrownBy(() -> new ZstdOneShot().decompress(input, NO_LIMIT))
                    .as("cut at %d of %d", cut, whole.length).isInstanceOf(CompressionRefused.class);
        }
        assertThat(new ZstdOneShot().decompress(whole, NO_LIMIT)).isEqualTo(writeText(length));
    }

    @Test
    @DisplayName("nothing at all is nothing, and with a limit it is refused")
    void readsNothing() {
        assertThat(new ZstdOneShot().decompress(new byte[0], NO_LIMIT)).isEmpty();
        assertThatThrownBy(() -> new ZstdOneShot().decompress(new byte[0], 10))
                .isInstanceOf(CompressionRefused.class);
    }
}
