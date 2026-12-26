package dev.jebol.domain.eval.compression;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LzmaRefusesInLittleMemoryTest {

    private static final int EIGHT_MEGABYTES = 8_000_000;

    @Test
    @DisplayName("three bytes said to be two gigabytes are refused in little memory")
    void takesLittleMemoryToRefuse() {
        byte[] statingTwoGigabytes = Lzma.compress(new byte[] {1, 2, 3}, 5);
        statingTwoGigabytes[statingTwoGigabytes.length - 1] = 0x7F;
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();

        assertThatThrownBy(() -> Lzma.decompress(statingTwoGigabytes, 0))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(threads.getCurrentThreadAllocatedBytes() - before).isLessThan(EIGHT_MEGABYTES);
    }
}
