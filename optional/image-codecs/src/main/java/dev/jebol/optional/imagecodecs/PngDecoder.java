package dev.jebol.optional.imagecodecs;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.host.ImagePort.Pixels;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.zip.CRC32;

public final class PngDecoder {

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int ONLY_FRAME = 1;
    private static final int HEADER_LENGTH = 13;
    private static final int GREY = 0;
    private static final int RGB = 2;
    private static final int PALETTE = 3;
    private static final int GREY_ALPHA = 4;
    private static final int RGBA = 6;
    private static final int OPAQUE = 255;
    private static final long LARGEST_PIXEL_COUNT = Integer.MAX_VALUE / 4;
    private static final int[][] ADAM7 = {
            {0, 0, 8, 8}, {4, 0, 8, 8}, {0, 4, 4, 8}, {2, 0, 4, 4}, {0, 2, 2, 4}, {1, 0, 2, 2}, {0, 1, 1, 2}};
    private static final int[][] ONE_PASS = {{0, 0, 1, 1}};

    private PngDecoder() {
    }

    private record Header(int wide, int high, int depth, int colourType, boolean interlaced) {

        int channels() {
            return switch (colourType) {
                case RGB -> 3;
                case GREY_ALPHA -> 2;
                case RGBA -> 4;
                default -> 1;
            };
        }

        int[][] passes() {
            return interlaced ? ADAM7 : ONE_PASS;
        }

        int countColumnsIn(int[] pass) {
            return (int) (((long) wide - pass[0] + pass[2] - 1) / pass[2]);
        }

        int countRowsIn(int[] pass) {
            return (int) (((long) high - pass[1] + pass[3] - 1) / pass[3]);
        }

        long countRowBytesIn(int[] pass) {
            return ((long) countColumnsIn(pass) * channels() * depth + 7) / 8;
        }

        boolean isValid() {
            boolean depthFits = switch (colourType) {
                case GREY -> depth == 1 || depth == 2 || depth == 4 || depth == 8 || depth == 16;
                case PALETTE -> depth == 1 || depth == 2 || depth == 4 || depth == 8;
                case RGB, GREY_ALPHA, RGBA -> depth == 8 || depth == 16;
                default -> false;
            };
            return depthFits && wide > 0 && high > 0 && (long) wide * high <= LARGEST_PIXEL_COUNT;
        }
    }

    private static final class Chunks {
        Header header;
        byte[] palette;
        byte[] transparency;
        private byte[] imageData = new byte[0];
        private int imageDataLength;

        void appendImageData(byte[] encoded, int from, int length) {
            if (imageDataLength + length > imageData.length) {
                imageData = Arrays.copyOf(imageData, Math.max(imageDataLength + length, imageData.length * 2));
            }
            System.arraycopy(encoded, from, imageData, imageDataLength, length);
            imageDataLength += length;
        }

        byte[] imageData() {
            return Arrays.copyOf(imageData, imageDataLength);
        }
    }

    public static boolean isPng(byte[] encoded) {
        return encoded.length >= SIGNATURE.length
                && Arrays.equals(encoded, 0, SIGNATURE.length, SIGNATURE, 0, SIGNATURE.length);
    }

    public static Optional<Pixels> decodeFrame(byte[] encoded, int frame) {
        if (frame != ONLY_FRAME || !isPng(encoded)) {
            return Optional.empty();
        }
        try {
            return readChunks(encoded).flatMap(PngDecoder::decodeImage);
        } catch (RuntimeException damaged) {
            return Optional.empty();
        }
    }

    private static Optional<Chunks> readChunks(byte[] encoded) {
        Chunks chunks = new Chunks();
        int at = SIGNATURE.length;
        while (at + 12 <= encoded.length) {
            int length = readInt(encoded, at);
            if (length < 0 || length > encoded.length - at - 12) {
                return Optional.empty();
            }
            String type = new String(encoded, at + 4, 4, StandardCharsets.US_ASCII);
            int data = at + 8;
            if (!checksumHolds(encoded, at + 4, length + 4, readInt(encoded, data + length))) {
                return Optional.empty();
            }
            switch (type) {
                case "IHDR" -> chunks.header = readHeader(encoded, data, length);
                case "PLTE" -> chunks.palette = Arrays.copyOfRange(encoded, data, data + length);
                case "tRNS" -> chunks.transparency = Arrays.copyOfRange(encoded, data, data + length);
                case "IDAT" -> chunks.appendImageData(encoded, data, length);
                case "IEND" -> {
                    return chunks.header == null ? Optional.empty() : Optional.of(chunks);
                }
                default -> {
                }
            }
            at = data + length + 4;
        }
        return Optional.empty();
    }

    private static Header readHeader(byte[] encoded, int data, int length) {
        if (length != HEADER_LENGTH || encoded[data + 10] != 0 || encoded[data + 11] != 0 || encoded[data + 12] > 1) {
            throw new IllegalArgumentException("not a PNG header this decoder reads");
        }
        Header header = new Header(readInt(encoded, data), readInt(encoded, data + 4),
                encoded[data + 8], encoded[data + 9], encoded[data + 12] == 1);
        if (!header.isValid()) {
            throw new IllegalArgumentException("not a PNG header this decoder reads");
        }
        return header;
    }

    private static boolean checksumHolds(byte[] encoded, int from, int length, int stored) {
        CRC32 crc = new CRC32();
        crc.update(encoded, from, length);
        return (int) crc.getValue() == stored;
    }

    private static Optional<Pixels> decodeImage(Chunks chunks) {
        Header header = chunks.header;
        if (header.colourType() == PALETTE && chunks.palette == null) {
            return Optional.empty();
        }
        long expected = countScanlineBytes(header);
        if (expected >= Integer.MAX_VALUE) {
            return Optional.empty();
        }
        byte[] scanlines = Encodings.inflateUpTo(chunks.imageData(), "zlib", (int) expected);
        if (scanlines.length < expected) {
            return Optional.empty();
        }
        byte[] rgba = new byte[header.wide() * header.high() * 4];
        int bitsPerPixel = header.channels() * header.depth();
        int bytesPerPixel = Math.max(1, bitsPerPixel / 8);
        int at = 0;
        for (int[] pass : header.passes()) {
            int passWide = header.countColumnsIn(pass);
            int passHigh = header.countRowsIn(pass);
            if (passWide <= 0 || passHigh <= 0) {
                continue;
            }
            int rowLength = (int) header.countRowBytesIn(pass);
            byte[] previous = new byte[rowLength];
            for (int row = 0; row < passHigh; row++) {
                byte[] current = unfilter(scanlines[at], scanlines, at + 1, rowLength, previous, bytesPerPixel);
                at += 1 + rowLength;
                placeRow(chunks, current, pass, row, passWide, rgba);
                previous = current;
            }
        }
        return Optional.of(new Pixels(header.wide(), header.high(), rgba));
    }

    private static long countScanlineBytes(Header header) {
        long bytes = 0;
        for (int[] pass : header.passes()) {
            if (header.countColumnsIn(pass) > 0 && header.countRowsIn(pass) > 0) {
                bytes += (1 + header.countRowBytesIn(pass)) * header.countRowsIn(pass);
            }
        }
        return bytes;
    }

    private static byte[] unfilter(byte filter, byte[] scanlines, int from, int length, byte[] previous,
                                   int bytesPerPixel) {
        byte[] row = Arrays.copyOfRange(scanlines, from, from + length);
        for (int at = 0; at < length; at++) {
            int left = at >= bytesPerPixel ? row[at - bytesPerPixel] & 0xFF : 0;
            int up = previous[at] & 0xFF;
            int upLeft = at >= bytesPerPixel ? previous[at - bytesPerPixel] & 0xFF : 0;
            int predicted = switch (filter) {
                case 0 -> 0;
                case 1 -> left;
                case 2 -> up;
                case 3 -> (left + up) >>> 1;
                case 4 -> paeth(left, up, upLeft);
                default -> throw new IllegalArgumentException("no such PNG filter");
            };
            row[at] = (byte) (row[at] + predicted);
        }
        return row;
    }

    private static int paeth(int left, int up, int upLeft) {
        int estimate = left + up - upLeft;
        int toLeft = Math.abs(estimate - left);
        int toUp = Math.abs(estimate - up);
        int toUpLeft = Math.abs(estimate - upLeft);
        if (toLeft <= toUp && toLeft <= toUpLeft) {
            return left;
        }
        return toUp <= toUpLeft ? up : upLeft;
    }

    private static void placeRow(Chunks chunks, byte[] row, int[] pass, int passRow, int passWide, byte[] rgba) {
        Header header = chunks.header;
        int y = pass[1] + passRow * pass[3];
        int[] samples = new int[header.channels()];
        int bit = 0;
        for (int column = 0; column < passWide; column++) {
            for (int channel = 0; channel < samples.length; channel++) {
                samples[channel] = readSample(row, bit, header.depth());
                bit += header.depth();
            }
            int pixel = y * header.wide() + pass[0] + column * pass[2];
            writeColour(chunks, samples, rgba, pixel * 4);
        }
    }

    private static int readSample(byte[] row, int bit, int depth) {
        if (depth == 16) {
            return (row[bit / 8] & 0xFF) << 8 | row[bit / 8 + 1] & 0xFF;
        }
        if (depth == 8) {
            return row[bit / 8] & 0xFF;
        }
        return (row[bit / 8] & 0xFF) >>> (8 - depth - bit % 8) & (1 << depth) - 1;
    }

    private static void writeColour(Chunks chunks, int[] samples, byte[] rgba, int at) {
        Header header = chunks.header;
        int depth = header.depth();
        switch (header.colourType()) {
            case GREY -> put(rgba, at, eight(samples[0], depth), eight(samples[0], depth), eight(samples[0], depth),
                    keyedAlpha(chunks.transparency, samples));
            case RGB -> put(rgba, at, eight(samples[0], depth), eight(samples[1], depth), eight(samples[2], depth),
                    keyedAlpha(chunks.transparency, samples));
            case PALETTE -> {
                int index = samples[0];
                if (index * 3 + 2 >= chunks.palette.length) {
                    throw new IllegalArgumentException("a palette index past the palette");
                }
                int alpha = chunks.transparency != null && index < chunks.transparency.length
                        ? chunks.transparency[index] & 0xFF : OPAQUE;
                put(rgba, at, chunks.palette[index * 3] & 0xFF, chunks.palette[index * 3 + 1] & 0xFF,
                        chunks.palette[index * 3 + 2] & 0xFF, alpha);
            }
            case GREY_ALPHA -> put(rgba, at, eight(samples[0], depth), eight(samples[0], depth),
                    eight(samples[0], depth), eight(samples[1], depth));
            default -> put(rgba, at, eight(samples[0], depth), eight(samples[1], depth), eight(samples[2], depth),
                    eight(samples[3], depth));
        }
    }

    private static int keyedAlpha(byte[] transparency, int[] samples) {
        if (transparency == null || transparency.length != samples.length * 2) {
            return OPAQUE;
        }
        for (int channel = 0; channel < samples.length; channel++) {
            int key = (transparency[channel * 2] & 0xFF) << 8 | transparency[channel * 2 + 1] & 0xFF;
            if (key != samples[channel]) {
                return OPAQUE;
            }
        }
        return 0;
    }

    private static int eight(int sample, int depth) {
        if (depth == 16) {
            return sample >>> 8;
        }
        return sample * 255 / ((1 << depth) - 1);
    }

    private static void put(byte[] rgba, int at, int red, int green, int blue, int alpha) {
        rgba[at] = (byte) red;
        rgba[at + 1] = (byte) green;
        rgba[at + 2] = (byte) blue;
        rgba[at + 3] = (byte) alpha;
    }

    private static int readInt(byte[] encoded, int at) {
        return (encoded[at] & 0xFF) << 24 | (encoded[at + 1] & 0xFF) << 16
                | (encoded[at + 2] & 0xFF) << 8 | encoded[at + 3] & 0xFF;
    }
}
