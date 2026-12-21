package org.jebol.application;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

public final class ColourBars {

    public static final int[][] BARS = {
            {255, 255, 255}, {255, 255, 0}, {0, 255, 255}, {0, 255, 0},
            {255, 0, 255}, {255, 0, 0}, {0, 0, 255}, {0, 0, 0}};

    private static final int CHANNEL_TOLERANCE = 24;
    private static final Pattern TUPLE = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)(?:\\.\\d+)?");

    private final int width;
    private final int height;

    public ColourBars(int width, int height) {
        if (width % (BARS.length * 2) != 0 || height % 2 != 0) {
            throw new IllegalArgumentException("bars need a width of whole even bars and an even height, not "
                    + width + "x" + height);
        }
        this.width = width;
        this.height = height;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int[] colourAt(int x) {
        return BARS[x / (width / BARS.length)];
    }

    public byte[] asRedGreenBlueAlpha() {
        byte[] pixels = new byte[width * height * 4];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int[] colour = colourAt(x);
                int at = (y * width + x) * 4;
                pixels[at] = (byte) colour[0];
                pixels[at + 1] = (byte) colour[1];
                pixels[at + 2] = (byte) colour[2];
                pixels[at + 3] = (byte) 255;
            }
        }
        return pixels;
    }

    public byte[] asYuyv() {
        byte[] frame = new byte[width * height * 2];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x += 2) {
                int[] yuv = convertToStudioYuv(colourAt(x));
                int at = (y * width + x) * 2;
                frame[at] = (byte) yuv[0];
                frame[at + 1] = (byte) yuv[1];
                frame[at + 2] = (byte) yuv[0];
                frame[at + 3] = (byte) yuv[2];
            }
        }
        return frame;
    }

    public byte[] asI420() {
        byte[] frame = new byte[width * height * 3 / 2];
        int chromaWidth = width / 2;
        int uAt = width * height;
        int vAt = uAt + chromaWidth * (height / 2);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int[] yuv = convertToStudioYuv(colourAt(x));
                frame[y * width + x] = (byte) yuv[0];
                if (x % 2 == 0 && y % 2 == 0) {
                    int chroma = (y / 2) * chromaWidth + x / 2;
                    frame[uAt + chroma] = (byte) yuv[1];
                    frame[vAt + chroma] = (byte) yuv[2];
                }
            }
        }
        return frame;
    }

    public static int[] convertToStudioYuv(int[] rgb) {
        double r = rgb[0];
        double g = rgb[1];
        double b = rgb[2];
        int luma = (int) Math.round(16 + (65.481 * r + 128.553 * g + 24.966 * b) / 255);
        int u = (int) Math.round(128 + (-37.797 * r - 74.203 * g + 112.0 * b) / 255);
        int v = (int) Math.round(128 + (112.0 * r - 93.786 * g - 18.214 * b) / 255);
        return new int[]{luma, u, v};
    }

    public String sampleBarCentresInRebol(String image) {
        return String.format("""
                collect [repeat bar %d [keep pick %s (to integer! %s/size/y / 2) * %s/size/x
                    + (to integer! (bar - 0.5) * %s/size/x / %d) + 1]]
                """, BARS.length, image, image, image, image, BARS.length);
    }

    public static void assertBars(String sampledTuples) {
        List<int[]> seen = new ArrayList<>();
        Matcher tuples = TUPLE.matcher(sampledTuples);
        while (tuples.find()) {
            seen.add(new int[]{Integer.parseInt(tuples.group(1)), Integer.parseInt(tuples.group(2)),
                    Integer.parseInt(tuples.group(3))});
        }
        assertThat(seen).as("the bars sampled from %s", sampledTuples).hasSize(BARS.length);
        for (int bar = 0; bar < BARS.length; bar++) {
            for (int channel = 0; channel < 3; channel++) {
                assertThat(seen.get(bar)[channel]).as("bar %d channel %d of %s", bar + 1, channel, sampledTuples)
                        .isCloseTo(BARS[bar][channel], within(CHANNEL_TOLERANCE));
            }
        }
    }
}
