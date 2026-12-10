package org.jebol.adapter.host;

import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.FrameSize;

import javax.imageio.ImageIO;
import javax.imageio.plugins.jpeg.JPEGHuffmanTable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;

final class MjpegFrames {

    private static final int MARKER_PREFIX = 0xFF;
    private static final int DEFINE_HUFFMAN_TABLE = 0xC4;
    private static final int START_OF_SCAN = 0xDA;
    private static final int MARKER_BYTES = 2;
    private static final int LENGTH_BYTES = 2;
    private static final int DC_LUMINANCE = 0x00;
    private static final int AC_LUMINANCE = 0x10;
    private static final int DC_CHROMINANCE = 0x01;
    private static final int AC_CHROMINANCE = 0x11;
    private static final byte[] STANDARD_TABLES_SEGMENT = buildStandardTablesSegment();

    private MjpegFrames() {
    }

    static Optional<CameraFrame> decodeOrSkip(byte[] buffer, int used) {
        try {
            byte[] jpeg = restoreHuffmanTables(Arrays.copyOf(buffer, used));
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(jpeg));
            return Optional.ofNullable(picture).map(MjpegFrames::convertToFrame);
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static byte[] restoreHuffmanTables(byte[] jpeg) {
        int at = MARKER_BYTES;
        while (at + MARKER_BYTES + LENGTH_BYTES <= jpeg.length && (jpeg[at] & 0xFF) == MARKER_PREFIX) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker == DEFINE_HUFFMAN_TABLE) {
                return jpeg;
            }
            if (marker == START_OF_SCAN) {
                return insertStandardTables(jpeg, at);
            }
            at += MARKER_BYTES + readSegmentLength(jpeg, at);
        }
        return jpeg;
    }

    private static int readSegmentLength(byte[] jpeg, int markerAt) {
        return ((jpeg[markerAt + 2] & 0xFF) << 8) | (jpeg[markerAt + 3] & 0xFF);
    }

    private static byte[] insertStandardTables(byte[] jpeg, int at) {
        ByteArrayOutputStream whole = new ByteArrayOutputStream();
        whole.write(jpeg, 0, at);
        whole.writeBytes(STANDARD_TABLES_SEGMENT);
        whole.write(jpeg, at, jpeg.length - at);
        return whole.toByteArray();
    }

    private static byte[] buildStandardTablesSegment() {
        ByteArrayOutputStream tables = new ByteArrayOutputStream();
        writeTable(tables, DC_LUMINANCE, JPEGHuffmanTable.StdDCLuminance);
        writeTable(tables, AC_LUMINANCE, JPEGHuffmanTable.StdACLuminance);
        writeTable(tables, DC_CHROMINANCE, JPEGHuffmanTable.StdDCChrominance);
        writeTable(tables, AC_CHROMINANCE, JPEGHuffmanTable.StdACChrominance);
        int length = LENGTH_BYTES + tables.size();
        ByteArrayOutputStream segment = new ByteArrayOutputStream();
        segment.write(MARKER_PREFIX);
        segment.write(DEFINE_HUFFMAN_TABLE);
        segment.write(length >> 8);
        segment.write(length);
        segment.writeBytes(tables.toByteArray());
        return segment.toByteArray();
    }

    private static void writeTable(ByteArrayOutputStream tables, int classAndSlot, JPEGHuffmanTable table) {
        tables.write(classAndSlot);
        for (short codesOfOneLength : table.getLengths()) {
            tables.write(codesOfOneLength);
        }
        for (short symbol : table.getValues()) {
            tables.write(symbol);
        }
    }

    private static CameraFrame convertToFrame(BufferedImage picture) {
        int width = picture.getWidth();
        int height = picture.getHeight();
        int[] packed = picture.getRGB(0, 0, width, height, null, 0, width);
        byte[] pixels = new byte[packed.length * 4];
        for (int pixel = 0; pixel < packed.length; pixel++) {
            int colour = packed[pixel];
            pixels[pixel * 4] = (byte) (colour >> 16);
            pixels[pixel * 4 + 1] = (byte) (colour >> 8);
            pixels[pixel * 4 + 2] = (byte) colour;
            pixels[pixel * 4 + 3] = (byte) 0xFF;
        }
        return new CameraFrame(new FrameSize(width, height), pixels);
    }
}
