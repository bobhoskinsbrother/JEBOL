package org.jebol.adapter.host;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

public final class ColourBarsInH264 {

    public static final int WIDTH = 320;
    public static final int HEIGHT = 240;
    public static final int RATE = 10;
    public static final int MOST_PER_PAYLOAD = 1200;

    static final int[][] BARS = {
            {255, 255, 255}, {255, 255, 0}, {0, 255, 255}, {0, 255, 0},
            {255, 0, 255}, {255, 0, 0}, {0, 0, 255}, {0, 0, 0}};

    private static final int MACROBLOCK = 16;
    private static final int I_PCM = 25;
    private static final int BASELINE = 66;
    private static final int CONSTRAINED = 0xC0;
    private static final int LEVEL_3 = 30;
    private static final int SEQUENCE_PARAMETERS_HEADER = 0x67;
    private static final int PICTURE_PARAMETERS_HEADER = 0x68;
    private static final int INSTANT_REFRESH_HEADER = 0x65;
    private static final int INTRA_SLICE = 7;
    private static final int FRAGMENTATION_UNIT = 28;
    private static final int FIRST_FRAGMENT = 0x80;
    private static final int LAST_FRAGMENT = 0x40;

    public static final byte[] SEQUENCE_PARAMETERS = unit(SEQUENCE_PARAMETERS_HEADER, sequenceParameters());
    public static final byte[] PICTURE_PARAMETERS = unit(PICTURE_PARAMETERS_HEADER, pictureParameters());

    private ColourBarsInH264() {
    }

    public static byte[] picture(int pictureId) {
        int[][] studio = new int[BARS.length][];
        for (int bar = 0; bar < BARS.length; bar++) {
            studio[bar] = toStudioYuv(BARS[bar]);
        }
        int barWidth = WIDTH / BARS.length;
        Bits out = new Bits();
        out.unsignedGolomb(0);
        out.unsignedGolomb(INTRA_SLICE);
        out.unsignedGolomb(0);
        out.bits(4, 0);
        out.unsignedGolomb(pictureId);
        out.bit(0);
        out.bit(0);
        out.signedGolomb(0);
        out.unsignedGolomb(1);
        for (int top = 0; top < HEIGHT; top += MACROBLOCK) {
            for (int left = 0; left < WIDTH; left += MACROBLOCK) {
                out.unsignedGolomb(I_PCM);
                out.alignWithZeros();
                out.raw(macroblockSamples(studio, left, barWidth));
            }
        }
        out.trailingBits();
        return unit(INSTANT_REFRESH_HEADER, out.toBytes());
    }

    public static List<byte[]> payloads(byte[] picture) {
        List<byte[]> payloads = new ArrayList<>(List.of(SEQUENCE_PARAMETERS, PICTURE_PARAMETERS));
        int header = picture[0] & 0xFF;
        for (int offset = 1; offset < picture.length; ) {
            int length = Math.min(MOST_PER_PAYLOAD, picture.length - offset);
            ByteArrayOutputStream fragment = new ByteArrayOutputStream();
            fragment.write((header & 0xE0) | FRAGMENTATION_UNIT);
            fragment.write((offset == 1 ? FIRST_FRAGMENT : 0)
                    | (offset + length == picture.length ? LAST_FRAGMENT : 0) | (header & 0x1F));
            fragment.write(picture, offset, length);
            payloads.add(fragment.toByteArray());
            offset += length;
        }
        return payloads;
    }

    static int[] toStudioYuv(int[] rgb) {
        double red = rgb[0];
        double green = rgb[1];
        double blue = rgb[2];
        int luma = (int) Math.round(16 + (65.481 * red + 128.553 * green + 24.966 * blue) / 255);
        int blueDifference = (int) Math.round(128 + (-37.797 * red - 74.203 * green + 112.0 * blue) / 255);
        int redDifference = (int) Math.round(128 + (112.0 * red - 93.786 * green - 18.214 * blue) / 255);
        return new int[] {Math.max(1, luma), Math.max(1, blueDifference), Math.max(1, redDifference)};
    }

    private static byte[] macroblockSamples(int[][] studio, int left, int barWidth) {
        byte[] samples = new byte[MACROBLOCK * MACROBLOCK * 3 / 2];
        int at = 0;
        for (int y = 0; y < MACROBLOCK; y++) {
            for (int x = 0; x < MACROBLOCK; x++) {
                samples[at++] = (byte) studio[(left + x) / barWidth][0];
            }
        }
        for (int plane = 1; plane <= 2; plane++) {
            for (int y = 0; y < MACROBLOCK / 2; y++) {
                for (int x = 0; x < MACROBLOCK / 2; x++) {
                    samples[at++] = (byte) studio[(left + 2 * x) / barWidth][plane];
                }
            }
        }
        return samples;
    }

    private static byte[] sequenceParameters() {
        Bits out = new Bits();
        out.bits(8, BASELINE);
        out.bits(8, CONSTRAINED);
        out.bits(8, LEVEL_3);
        out.unsignedGolomb(0);
        out.unsignedGolomb(0);
        out.unsignedGolomb(2);
        out.unsignedGolomb(1);
        out.bit(0);
        out.unsignedGolomb(WIDTH / MACROBLOCK - 1);
        out.unsignedGolomb(HEIGHT / MACROBLOCK - 1);
        out.bit(1);
        out.bit(1);
        out.bit(0);
        out.bit(1);
        out.bits(4, 0);
        out.bit(1);
        out.bits(32, 1);
        out.bits(32, 2 * RATE);
        out.bit(1);
        out.bits(4, 0);
        out.trailingBits();
        return out.toBytes();
    }

    private static byte[] pictureParameters() {
        Bits out = new Bits();
        out.unsignedGolomb(0);
        out.unsignedGolomb(0);
        out.bit(0);
        out.bit(0);
        out.unsignedGolomb(0);
        out.unsignedGolomb(0);
        out.unsignedGolomb(0);
        out.bit(0);
        out.bits(2, 0);
        out.signedGolomb(0);
        out.signedGolomb(0);
        out.signedGolomb(0);
        out.bit(1);
        out.bit(0);
        out.bit(0);
        out.trailingBits();
        return out.toBytes();
    }

    static byte[] unit(int header, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(header);
        int zeros = 0;
        for (byte value : payload) {
            if (zeros == 2 && (value & 0xFF) <= 3) {
                out.write(3);
                zeros = 0;
            }
            out.write(value);
            zeros = value == 0 ? zeros + 1 : 0;
        }
        return out.toByteArray();
    }

    private static final class Bits {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private int current;
        private int filled;

        void bit(int value) {
            current = (current << 1) | (value & 1);
            if (++filled == 8) {
                bytes.write(current);
                current = 0;
                filled = 0;
            }
        }

        void bits(int count, int value) {
            for (int at = count - 1; at >= 0; at--) {
                bit(value >> at);
            }
        }

        void unsignedGolomb(int value) {
            int coded = value + 1;
            int length = 32 - Integer.numberOfLeadingZeros(coded);
            bits(length - 1, 0);
            bits(length, coded);
        }

        void signedGolomb(int value) {
            unsignedGolomb(value <= 0 ? -2 * value : 2 * value - 1);
        }

        void alignWithZeros() {
            while (filled != 0) {
                bit(0);
            }
        }

        void trailingBits() {
            bit(1);
            alignWithZeros();
        }

        void raw(byte[] values) {
            bytes.writeBytes(values);
        }

        byte[] toBytes() {
            return bytes.toByteArray();
        }
    }
}
