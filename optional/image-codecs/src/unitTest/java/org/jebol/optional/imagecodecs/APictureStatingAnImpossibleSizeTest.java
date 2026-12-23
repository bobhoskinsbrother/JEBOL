package org.jebol.optional.imagecodecs;

import com.sun.management.ThreadMXBean;
import org.jebol.domain.host.ImagePort.Pixels;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static org.assertj.core.api.Assertions.assertThat;

class APictureStatingAnImpossibleSizeTest {

    private static final int SCREEN_SIZE_AT = 6;
    private static final int FRAME_SIZE_AT = 5;
    private static final byte FRAME_START = 0x2C;
    private static final long SIXTEEN_MEGABYTES = 16L << 20;

    private static byte[] soundGif() {
        return GifEncoder.encode(new Pixels(2, 1, new byte[] {1, 2, 3, -1, 4, 5, 6, -1}));
    }

    private static void writeSize(byte[] gif, int at, int wide, int high) {
        gif[at] = (byte) wide;
        gif[at + 1] = (byte) (wide >> 8);
        gif[at + 2] = (byte) high;
        gif[at + 3] = (byte) (high >> 8);
    }

    private static int findFrame(byte[] gif) {
        int colours = 1 << ((gif[10] & 0x07) + 1);
        int at = 13 + ((gif[10] & 0x80) != 0 ? colours * 3 : 0);
        while (gif[at] != FRAME_START) {
            at++;
        }
        return at;
    }

    @ParameterizedTest(name = "{0} by {1}")
    @CsvSource({"65535, 65535", "32768, 65535", "46341, 46341", "23171, 23171"})
    @DisplayName("a GIF whose screen or frame holds more bytes than an array is not a picture")
    void refusesAGifTooBigForAnArray(int wide, int high) {
        byte[] screen = soundGif();
        writeSize(screen, SCREEN_SIZE_AT, wide, high);
        byte[] frame = soundGif();
        writeSize(frame, findFrame(frame) + FRAME_SIZE_AT, wide, high);

        assertThat(GifDecoder.decodeFrame(screen, 1)).isEmpty();
        assertThat(GifDecoder.decodeFrame(frame, 1)).isEmpty();
    }

    @ParameterizedTest(name = "{0} by {1}")
    @CsvSource({"65535, 65535", "2147483647, 2147483647", "65536, 65536", "23171, 23171", "20000, 20000"})
    @DisplayName("a QOI picture stating far more pixels than its bytes can make is not a picture")
    void refusesAQoiOfMorePixelsThanItsBytesMake(int wide, int high) {
        byte[] stated = Qoi.encode(2, 1, new byte[] {1, 2, 3, -1, 4, 5, 6, -1});
        ByteBuffer.wrap(stated).putInt(4, wide).putInt(8, high);

        assertThat(Qoi.decode(stated)).isNull();
    }

    @Test
    @DisplayName("a QOI picture of one colour, the most pixels a byte can make, is read")
    void readsAQoiOfOneColour() {
        byte[] pixels = new byte[500 * 400 * 4];

        Qoi.Decoded read = Qoi.decode(Qoi.encode(500, 400, pixels));

        assertThat(read.pixels()).isEqualTo(pixels);
    }

    @ParameterizedTest(name = "{0} by {1}")
    @CsvSource({"20000, 20000", "23000, 23000", "1, 1"})
    @DisplayName("a PNG whose data does not match its stated size is refused in little memory")
    void refusesAPngWhoseDataDoesNotMatch(int wide, int high) {
        byte[] twoHundredMegabytesOrNothing = wide == 1 ? pngOf(wide, high, 200 << 20) : pngOf(wide, high, 100);
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();

        PngDecoder.decodeFrame(twoHundredMegabytesOrNothing, 1);

        assertThat(threads.getCurrentThreadAllocatedBytes() - before).isLessThan(SIXTEEN_MEGABYTES);
    }

    private static byte[] pngOf(int wide, int high, int inflatedBytes) {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        png.writeBytes(chunk("IHDR", ByteBuffer.allocate(13).putInt(wide).putInt(high)
                .put((byte) 8).put((byte) 6).array()));
        png.writeBytes(chunk("IDAT", deflateZeros(inflatedBytes)));
        png.writeBytes(chunk("IEND", new byte[0]));
        return png.toByteArray();
    }

    private static byte[] deflateZeros(int howMany) {
        Deflater deflater = new Deflater();
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        byte[] page = new byte[1 << 16];
        deflater.setInput(new byte[howMany]);
        deflater.finish();
        while (!deflater.finished()) {
            packed.write(page, 0, deflater.deflate(page));
        }
        deflater.end();
        return packed.toByteArray();
    }

    private static byte[] chunk(String type, byte[] data) {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        return ByteBuffer.allocate(12 + data.length).putInt(data.length).put(name).put(data)
                .putInt((int) crc.getValue()).array();
    }
}
