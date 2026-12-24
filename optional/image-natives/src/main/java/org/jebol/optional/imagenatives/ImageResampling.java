package org.jebol.optional.imagenatives;

import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.ImageStorage;
import org.jebol.domain.value.Raised;

import java.util.Arrays;
import java.util.Optional;

final class ImageResampling {

    private static final double GREATEST_BLUR = 100.0;

    private static final double NARROWEST_REACH = 0.5;

    private static final double EPSILON = 1.0e-12;

    private static final double OPAQUE = 255.0;

    private static final int CHANNELS = 4;

    private final ImageStorage original;

    private final int wide;

    private final int high;

    private final double blur;

    private final boolean transparent;

    private final ResizeFilter filter;

    ImageResampling(ImageStorage original, int wide, int high, Optional<ResizeFilter> asked, double blur) {
        this.original = original;
        this.wide = wide;
        this.high = high;
        this.blur = blur < GREATEST_BLUR ? blur : GREATEST_BLUR;
        this.transparent = original.hasAlpha();
        this.filter = asked.orElseGet(this::chooseFilter);
    }

    ImageStorage resample() {
        int columns = original.wide();
        int rows = original.high();
        byte[] pixels = Arrays.copyOf(original.copyRedGreenBlueAlphaFrom(1), columns * rows * CHANNELS);
        if (wide == columns && high == rows && blur == 1.0) {
            return ImageStorage.holding(wide, high, pixels);
        }
        boolean isAcrossFirst = (long) wide * (rows + high) > (long) high * (columns + wide);
        requireRoomFor(wide, high);
        requireRoomFor(isAcrossFirst ? wide : columns, isAcrossFirst ? rows : high);
        byte[] resampled = isAcrossFirst
                ? resampleDown(resampleAcross(pixels, columns, rows, wide), wide, rows, high)
                : resampleAcross(resampleDown(pixels, columns, rows, high), columns, high, wide);
        return ImageStorage.holding(wide, high, resampled);
    }

    private static void requireRoomFor(int columns, int rows) {
        if (!ImageStorage.fitsInArray(columns, rows)) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
    }

    private ResizeFilter chooseFilter() {
        double acrossFactor = (double) wide / original.wide();
        double downFactor = (double) high / original.high();
        return transparent || acrossFactor * downFactor > 1.0
                ? ResizeFilter.MITCHELL
                : ResizeFilter.LANCZOS;
    }

    private byte[] resampleAcross(byte[] from, int before, int rows, int after) {
        byte[] into = new byte[after * rows * CHANNELS];
        for (int column = 0; column < after; column++) {
            NearbyPixels near = findPixelsNear(column, before, after);
            for (int row = 0; row < rows; row++) {
                near.blend(from, row * before, 1, into, row * after + column);
            }
        }
        return into;
    }

    private byte[] resampleDown(byte[] from, int columns, int before, int after) {
        byte[] into = new byte[columns * after * CHANNELS];
        for (int row = 0; row < after; row++) {
            NearbyPixels near = findPixelsNear(row, before, after);
            for (int column = 0; column < columns; column++) {
                near.blend(from, column, columns, into, row * columns + column);
            }
        }
        return into;
    }

    private NearbyPixels findPixelsNear(int place, int before, int after) {
        double factor = (double) after / before;
        double stretch = blur * Math.max(1.0 / factor, 1.0);
        double reach = stretch * filter.support();
        if (reach <= NARROWEST_REACH) {
            reach = NARROWEST_REACH + EPSILON;
            stretch = 1.0;
        }
        double scale = 1.0 / stretch;
        double centre = (place + 0.5) / factor;
        int first = (int) Math.max(centre - reach + 0.5, 0);
        int end = (int) Math.min(centre + reach + 0.5, before);
        double[] weights = new double[Math.max(0, end - first)];
        double total = 0.0;
        for (int at = 0; at < weights.length; at++) {
            weights[at] = filter.weigh(scale * ((double) first + at - centre + 0.5));
            total += weights[at];
        }
        if (total != 0.0 && total != 1.0) {
            double share = 1.0 / total;
            for (int at = 0; at < weights.length; at++) {
                weights[at] *= share;
            }
        }
        return new NearbyPixels(first, weights, transparent);
    }

    private record NearbyPixels(int first, double[] weights, boolean transparent) {

        void blend(byte[] from, int start, int step, byte[] into, int target) {
            double red = 0.0;
            double green = 0.0;
            double blue = 0.0;
            double alpha = 0.0;
            double coverage = 0.0;
            for (int at = 0; at < weights.length; at++) {
                int pixel = (start + (first + at) * step) * CHANNELS;
                int opacity = from[pixel + 3] & 0xFF;
                double share = transparent ? weights[at] * (opacity / OPAQUE) : weights[at];
                red += share * (from[pixel] & 0xFF);
                green += share * (from[pixel + 1] & 0xFF);
                blue += share * (from[pixel + 2] & 0xFF);
                alpha += weights[at] * opacity;
                coverage += share;
            }
            double evenOut = transparent && Math.abs(coverage) > EPSILON ? 1.0 / coverage : 1.0;
            int written = target * CHANNELS;
            into[written] = roundToOctet(red * evenOut);
            into[written + 1] = roundToOctet(green * evenOut);
            into[written + 2] = roundToOctet(blue * evenOut);
            into[written + 3] = transparent ? roundToOctet(alpha) : (byte) OPAQUE;
        }

        private static byte roundToOctet(double amount) {
            if (amount < 0.0) {
                return 0;
            }
            return amount > OPAQUE ? (byte) 0xFF : (byte) (int) (amount + 0.5);
        }
    }
}
