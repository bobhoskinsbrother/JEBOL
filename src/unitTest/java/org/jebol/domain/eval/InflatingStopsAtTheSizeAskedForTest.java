package org.jebol.domain.eval;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class InflatingStopsAtTheSizeAskedForTest {

    private static final int ONE_MEGABYTE = 1 << 20;
    private static final int MEGABYTES_HELD = 200;

    private static byte[] compressZeros(String method) throws IOException {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (OutputStream into = openCompressor(method, compressed)) {
            byte[] zeros = new byte[ONE_MEGABYTE];
            for (int each = 0; each < MEGABYTES_HELD; each++) {
                into.write(zeros);
            }
        }
        return compressed.toByteArray();
    }

    private static OutputStream openCompressor(String method, OutputStream compressed) throws IOException {
        return switch (method) {
            case "gzip" -> new GZIPOutputStream(compressed);
            case "zlib" -> new DeflaterOutputStream(compressed);
            default -> new DeflaterOutputStream(compressed, new Deflater(Deflater.DEFAULT_COMPRESSION, true));
        };
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"gzip", "zlib", "deflate"})
    @DisplayName("two hundred megabytes asked to fit in a thousand bytes take little memory")
    void stopsOncePastTheSize(String method) throws IOException {
        byte[] compressed = compressZeros(method);
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();

        byte[] read = Encodings.inflateUpTo(compressed, method, 1000);

        assertThat(read.length).isEqualTo(1001);
        assertThat(threads.getCurrentThreadAllocatedBytes() - before).isLessThan(8L * ONE_MEGABYTE);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"gzip", "zlib", "deflate"})
    @DisplayName("data of the size asked for is read whole")
    void readsDataOfTheSize(String method) throws IOException {
        byte[] read = Encodings.inflateUpTo(compressZeros(method), method, MEGABYTES_HELD * ONE_MEGABYTE);

        assertThat(read.length).isEqualTo(MEGABYTES_HELD * ONE_MEGABYTE);
    }
}
