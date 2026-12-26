package dev.jebol.optional.imagecodecs;

import dev.jebol.domain.host.ImagePort.Pixels;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static org.assertj.core.api.Assertions.assertThat;

class PngDecoderTest {

    private static final int GREY = 0;
    private static final int RGB = 2;
    private static final int PALETTE = 3;
    private static final int GREY_ALPHA = 4;
    private static final int RGBA = 6;

    private static final int[][] ADAM7 = {
            {0, 0, 8, 8}, {4, 0, 8, 8}, {0, 4, 4, 8}, {2, 0, 4, 4}, {0, 2, 2, 4}, {1, 0, 2, 2}, {0, 1, 1, 2}};

    private record Picture(int wide, int high, int colourType, int depth, int[][] samples,
                           byte[] palette, int[] transparent) {

        int channels() {
            return switch (colourType) {
                case RGB -> 3;
                case GREY_ALPHA -> 2;
                case RGBA -> 4;
                default -> 1;
            };
        }
    }

    static Stream<Arguments> everyKindOfPng() {
        List<Arguments> kinds = new ArrayList<>();
        int[][] sizes = {{1, 1}, {2, 1}, {1, 2}, {5, 3}, {8, 8}, {9, 9}, {17, 4}};
        int[][] typesAndDepths = {
                {GREY, 1}, {GREY, 2}, {GREY, 4}, {GREY, 8}, {GREY, 16},
                {RGB, 8}, {RGB, 16},
                {PALETTE, 1}, {PALETTE, 2}, {PALETTE, 4}, {PALETTE, 8},
                {GREY_ALPHA, 8}, {GREY_ALPHA, 16},
                {RGBA, 8}, {RGBA, 16}};
        for (int[] typeAndDepth : typesAndDepths) {
            for (int[] size : sizes) {
                for (boolean interlaced : new boolean[] {false, true}) {
                    kinds.add(Arguments.of(typeAndDepth[0], typeAndDepth[1], size[0], size[1], interlaced, false));
                }
            }
            if (typeAndDepth[0] == GREY || typeAndDepth[0] == RGB || typeAndDepth[0] == PALETTE) {
                kinds.add(Arguments.of(typeAndDepth[0], typeAndDepth[1], 9, 9, true, true));
            }
        }
        return kinds.stream();
    }

    @ParameterizedTest(name = "colour type {0} at {1} bits, {2}x{3}, interlaced {4}, transparency chunk {5}")
    @MethodSource("everyKindOfPng")
    @DisplayName("Every colour type, bit depth, filter and interlacing decodes to the straight colours it holds")
    void decodesEveryKind(int colourType, int depth, int wide, int high, boolean interlaced, boolean withTransparency)
            throws IOException {
        Picture picture = randomPicture(colourType, depth, wide, high, withTransparency,
                new Random(colourType * 1000L + depth * 100L + wide * 10L + high + (interlaced ? 7 : 0)));
        byte[] png = write(picture, interlaced, 1);

        assertTheJdkReadsTheSamples(png, picture);
        Pixels decoded = PngDecoder.decodeFrame(png, 1).orElseThrow();

        assertThat(decoded.wide()).isEqualTo(wide);
        assertThat(decoded.high()).isEqualTo(high);
        assertThat(decoded.rgba()).isEqualTo(expectedRgba(picture));
    }

    @Test
    @DisplayName("Image data split across several IDAT chunks, after a chunk it does not know, still decodes")
    void decodesSplitData() throws IOException {
        Picture picture = randomPicture(RGBA, 8, 9, 9, false, new Random(5));
        byte[] png = write(picture, false, 7);

        assertTheJdkReadsTheSamples(png, picture);
        assertThat(PngDecoder.decodeFrame(png, 1).orElseThrow().rgba()).isEqualTo(expectedRgba(picture));
    }

    @Test
    @DisplayName("A half-transparent pixel keeps its colour exactly: nothing is premultiplied")
    void keepsStraightColour() {
        Picture picture = new Picture(1, 1, RGBA, 8, new int[][] {{10, 20, 30, 40}}, null, null);

        assertThat(PngDecoder.decodeFrame(write(picture, false, 1), 1).orElseThrow().rgba())
                .containsExactly(10, 20, 30, 40);
    }

    @Test
    @DisplayName("A PNG has one frame, so any other is not there")
    void hasOneFrame() {
        byte[] png = write(randomPicture(RGB, 8, 2, 2, false, new Random(1)), false, 1);

        assertThat(PngDecoder.decodeFrame(png, 1)).isPresent();
        assertThat(PngDecoder.decodeFrame(png, 2)).isEmpty();
        assertThat(PngDecoder.decodeFrame(png, 0)).isEmpty();
    }

    @Test
    @DisplayName("Only the PNG signature is taken for a PNG")
    void recognisesTheSignature() {
        byte[] png = write(randomPicture(RGB, 8, 2, 2, false, new Random(1)), false, 1);

        assertThat(PngDecoder.isPng(png)).isTrue();
        assertThat(PngDecoder.isPng(Arrays.copyOf(png, 7))).isFalse();
        assertThat(PngDecoder.isPng("GIF89a and more".getBytes(StandardCharsets.US_ASCII))).isFalse();
    }

    @Test
    @DisplayName("A cut-short file, a damaged checksum or damaged image data is refused, not half read")
    void refusesDamage() {
        byte[] png = write(randomPicture(RGBA, 8, 9, 9, false, new Random(3)), false, 1);
        byte[] damagedChecksum = png.clone();
        damagedChecksum[29] ^= 1;
        int imageData = firstImageDataAt(png) + 6;
        byte[] damagedData = png.clone();
        damagedData[imageData] ^= (byte) 0xFF;

        assertThat(PngDecoder.decodeFrame(Arrays.copyOf(png, png.length - 20), 1)).isEmpty();
        assertThat(PngDecoder.decodeFrame(damagedChecksum, 1)).isEmpty();
        assertThat(PngDecoder.decodeFrame(damagedData, 1)).isEmpty();
        assertThat(PngDecoder.decodeFrame(Arrays.copyOf(png, 8), 1)).isEmpty();
    }

    private static int firstImageDataAt(byte[] haystack) {
        byte[] wanted = "IDAT".getBytes(StandardCharsets.US_ASCII);
        for (int at = 0; at + wanted.length <= haystack.length; at++) {
            if (Arrays.equals(haystack, at, at + wanted.length, wanted, 0, wanted.length)) {
                return at;
            }
        }
        throw new AssertionError("the file has no image data");
    }

    private static Picture randomPicture(int colourType, int depth, int wide, int high, boolean withTransparency,
                                         Random random) {
        int channels = new Picture(0, 0, colourType, depth, null, null, null).channels();
        int top = colourType == PALETTE ? Math.min(255, (1 << depth) - 1) : (1 << depth) - 1;
        int[][] samples = new int[wide * high][channels];
        for (int[] pixel : samples) {
            for (int channel = 0; channel < channels; channel++) {
                pixel[channel] = random.nextInt(top + 1);
            }
        }
        byte[] palette = null;
        if (colourType == PALETTE) {
            palette = new byte[(top + 1) * 3];
            random.nextBytes(palette);
        }
        int[] transparent = null;
        if (withTransparency) {
            transparent = colourType == PALETTE
                    ? Arrays.copyOf(new int[] {0, 128, 255, 7}, Math.min(4, top + 1))
                    : samples[wide * high / 2].clone();
        }
        return new Picture(wide, high, colourType, depth, samples, palette, transparent);
    }

    private static byte[] expectedRgba(Picture picture) {
        byte[] rgba = new byte[picture.wide() * picture.high() * 4];
        for (int at = 0; at < picture.samples().length; at++) {
            int[] pixel = picture.samples()[at];
            int[] colour = switch (picture.colourType()) {
                case GREY -> new int[] {eight(pixel[0], picture.depth()), eight(pixel[0], picture.depth()),
                        eight(pixel[0], picture.depth()), keyedAlpha(picture, pixel)};
                case RGB -> new int[] {eight(pixel[0], picture.depth()), eight(pixel[1], picture.depth()),
                        eight(pixel[2], picture.depth()), keyedAlpha(picture, pixel)};
                case PALETTE -> new int[] {picture.palette()[pixel[0] * 3] & 0xFF,
                        picture.palette()[pixel[0] * 3 + 1] & 0xFF, picture.palette()[pixel[0] * 3 + 2] & 0xFF,
                        picture.transparent() != null && pixel[0] < picture.transparent().length
                                ? picture.transparent()[pixel[0]] : 255};
                case GREY_ALPHA -> new int[] {eight(pixel[0], picture.depth()), eight(pixel[0], picture.depth()),
                        eight(pixel[0], picture.depth()), eight(pixel[1], picture.depth())};
                default -> new int[] {eight(pixel[0], picture.depth()), eight(pixel[1], picture.depth()),
                        eight(pixel[2], picture.depth()), eight(pixel[3], picture.depth())};
            };
            for (int channel = 0; channel < 4; channel++) {
                rgba[at * 4 + channel] = (byte) colour[channel];
            }
        }
        return rgba;
    }

    private static int keyedAlpha(Picture picture, int[] pixel) {
        return picture.transparent() != null && Arrays.equals(picture.transparent(), pixel) ? 0 : 255;
    }

    private static int eight(int sample, int depth) {
        if (depth == 16) {
            return sample >> 8;
        }
        return sample * 255 / ((1 << depth) - 1);
    }

    private static void assertTheJdkReadsTheSamples(byte[] png, Picture picture) throws IOException {
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(png));
        Raster raster = read.getRaster();
        for (int y = 0; y < picture.high(); y++) {
            for (int x = 0; x < picture.wide(); x++) {
                int[] pixel = picture.samples()[y * picture.wide() + x];
                for (int channel = 0; channel < picture.channels(); channel++) {
                    boolean widenedByTheJdk = raster.getSampleModel().getSampleSize(channel) != picture.depth();
                    assertThat(raster.getSample(x, y, channel)).isEqualTo(
                            widenedByTheJdk ? eight(pixel[channel], picture.depth()) : pixel[channel]);
                }
            }
        }
    }

    private static byte[] write(Picture picture, boolean interlaced, int imageDataChunks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        byte[] header = new byte[13];
        putInt(header, 0, picture.wide());
        putInt(header, 4, picture.high());
        header[8] = (byte) picture.depth();
        header[9] = (byte) picture.colourType();
        header[12] = (byte) (interlaced ? 1 : 0);
        chunk(out, "IHDR", header);
        chunk(out, "tEXt", "Comment\0made by the test".getBytes(StandardCharsets.US_ASCII));
        if (picture.palette() != null) {
            chunk(out, "PLTE", picture.palette());
        }
        if (picture.transparent() != null) {
            chunk(out, "tRNS", transparency(picture));
        }
        byte[] compressed = deflate(scanlines(picture, interlaced));
        int share = Math.max(1, (compressed.length + imageDataChunks - 1) / imageDataChunks);
        for (int from = 0; from < compressed.length; from += share) {
            chunk(out, "IDAT", Arrays.copyOfRange(compressed, from, Math.min(compressed.length, from + share)));
        }
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static byte[] transparency(Picture picture) {
        if (picture.colourType() == PALETTE) {
            byte[] alphas = new byte[picture.transparent().length];
            for (int at = 0; at < alphas.length; at++) {
                alphas[at] = (byte) picture.transparent()[at];
            }
            return alphas;
        }
        byte[] key = new byte[picture.transparent().length * 2];
        for (int at = 0; at < picture.transparent().length; at++) {
            key[at * 2] = (byte) (picture.transparent()[at] >> 8);
            key[at * 2 + 1] = (byte) picture.transparent()[at];
        }
        return key;
    }

    private static byte[] scanlines(Picture picture, boolean interlaced) {
        ByteArrayOutputStream rows = new ByteArrayOutputStream();
        int[][] passes = interlaced ? ADAM7 : new int[][] {{0, 0, 1, 1}};
        int bitsPerPixel = picture.channels() * picture.depth();
        int bytesPerPixel = Math.max(1, bitsPerPixel / 8);
        int rowNumber = 0;
        for (int[] pass : passes) {
            int passWide = (picture.wide() - pass[0] + pass[2] - 1) / pass[2];
            int passHigh = (picture.high() - pass[1] + pass[3] - 1) / pass[3];
            if (passWide <= 0 || passHigh <= 0) {
                continue;
            }
            byte[] previous = new byte[(passWide * bitsPerPixel + 7) / 8];
            for (int row = 0; row < passHigh; row++) {
                byte[] raw = packRow(picture, pass, row, passWide);
                int filter = rowNumber++ % 5;
                rows.write(filter);
                rows.writeBytes(filterRow(filter, raw, previous, bytesPerPixel));
                previous = raw;
            }
        }
        return rows.toByteArray();
    }

    private static byte[] packRow(Picture picture, int[] pass, int row, int passWide) {
        int y = pass[1] + row * pass[3];
        int depth = picture.depth();
        byte[] packed = new byte[(passWide * picture.channels() * depth + 7) / 8];
        int bit = 0;
        for (int column = 0; column < passWide; column++) {
            int[] pixel = picture.samples()[y * picture.wide() + pass[0] + column * pass[2]];
            for (int sample : pixel) {
                if (depth == 16) {
                    packed[bit / 8] = (byte) (sample >> 8);
                    packed[bit / 8 + 1] = (byte) sample;
                } else {
                    packed[bit / 8] |= (byte) (sample << (8 - depth - bit % 8));
                }
                bit += depth;
            }
        }
        return packed;
    }

    private static byte[] filterRow(int filter, byte[] raw, byte[] previous, int bytesPerPixel) {
        byte[] filtered = new byte[raw.length];
        for (int at = 0; at < raw.length; at++) {
            int left = at >= bytesPerPixel ? raw[at - bytesPerPixel] & 0xFF : 0;
            int up = previous[at] & 0xFF;
            int upLeft = at >= bytesPerPixel ? previous[at - bytesPerPixel] & 0xFF : 0;
            int predicted = switch (filter) {
                case 1 -> left;
                case 2 -> up;
                case 3 -> (left + up) / 2;
                case 4 -> paeth(left, up, upLeft);
                default -> 0;
            };
            filtered[at] = (byte) ((raw[at] & 0xFF) - predicted);
        }
        return filtered;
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

    private static byte[] deflate(byte[] data) {
        Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (!deflater.finished()) {
            out.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] length = new byte[4];
        putInt(length, 0, data.length);
        out.writeBytes(length);
        byte[] named = type.getBytes(StandardCharsets.US_ASCII);
        out.writeBytes(named);
        out.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(named);
        crc.update(data);
        byte[] check = new byte[4];
        putInt(check, 0, (int) crc.getValue());
        out.writeBytes(check);
    }

    private static void putInt(byte[] into, int at, int value) {
        into[at] = (byte) (value >>> 24);
        into[at + 1] = (byte) (value >>> 16);
        into[at + 2] = (byte) (value >>> 8);
        into[at + 3] = (byte) value;
    }
}
