package org.jebol.optional.pngfilter;

import java.util.Arrays;
import java.util.List;

final class PngFilters {

    static final List<String> NAMES = List.of("sub", "up", "average", "paeth");

    private static final int FIRST_FILTER = 1;

    private PngFilters() {
    }

    static byte[] filter(byte[] data, int width, int filter, int bytesPerPixel) {
        int rows = data.length / width;
        byte[] out = new byte[data.length];
        byte[] previous = makeZeroLineAbove(width);
        for (int row = 0; row < rows; row++) {
            int from = row * width;
            applyOneLine(data, from, out, from, width, filter, bytesPerPixel,
                    previous, true);
            previous = Arrays.copyOfRange(data, from, from + width);
        }
        return out;
    }

    static byte[] unfilter(byte[] data, int width, int namedFilter, int bytesPerPixel) {
        boolean everyLineOpensWithItsOwnFilterByte = namedFilter < 0;
        int stride = everyLineOpensWithItsOwnFilterByte ? width + 1 : width;
        int rows = data.length / stride;
        byte[] out = new byte[everyLineOpensWithItsOwnFilterByte ? data.length - rows : data.length];
        byte[] previous = makeZeroLineAbove(width);
        for (int row = 0; row < rows; row++) {
            int from = row * stride;
            int filter = namedFilter;
            if (everyLineOpensWithItsOwnFilterByte) {
                filter = data[from] & 0xFF;
                from++;
            }
            int into = row * width;
            applyOneLine(data, from, out, into, width, filter, bytesPerPixel,
                    previous, false);
            previous = Arrays.copyOfRange(out, into, into + width);
        }
        return out;
    }

    private static byte[] makeZeroLineAbove(int width) {
        return new byte[width];
    }

    private static void applyOneLine(
            byte[] source, int from, byte[] out, int into, int width,
            int filter, int bytesPerPixel, byte[] previous, boolean filtering) {

        if (filter < FIRST_FILTER || filter > NAMES.size()) {
            return;
        }
        for (int at = 0; at < width; at++) {
            int here = source[from + at] & 0xFF;
            int left = at >= bytesPerPixel
                    ? (filtering
                            ? source[from + at - bytesPerPixel] & 0xFF
                            : out[into + at - bytesPerPixel] & 0xFF)
                    : 0;
            int above = previous[at] & 0xFF;
            int aboveLeft = at >= bytesPerPixel
                    ? previous[at - bytesPerPixel] & 0xFF
                    : 0;
            int prediction = switch (filter) {
                case 1 -> left;
                case 2 -> above;
                case 3 -> (left + above) >> 1;
                case 4 -> predictWithPaeth(left, above, aboveLeft);
                default -> 0;
            };
            out[into + at] = (byte) (filtering ? here - prediction : here + prediction);
        }
    }

    private static int predictWithPaeth(int left, int above, int aboveLeft) {
        int estimate = left + above - aboveLeft;
        int toLeft = Math.abs(estimate - left);
        int toAbove = Math.abs(estimate - above);
        int toAboveLeft = Math.abs(estimate - aboveLeft);
        if (toLeft <= toAbove && toLeft <= toAboveLeft) {
            return left;
        }
        return toAbove <= toAboveLeft ? above : aboveLeft;
    }
}
