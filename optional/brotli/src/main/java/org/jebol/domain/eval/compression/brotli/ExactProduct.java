package org.jebol.domain.eval.compression.brotli;

final class ExactProduct {

    private static final double SPLITS_INTO_HALVES = 0x1p27 + 1;

    private ExactProduct() {
    }

    static double roundingError(double first, double second) {
        double product = first * second;
        double firstUpper = upperHalf(first);
        double firstLower = first - firstUpper;
        double secondUpper = upperHalf(second);
        double secondLower = second - secondUpper;
        double withoutUppers = firstUpper * secondUpper - product;
        double withoutFirstUpper = withoutUppers + firstUpper * secondLower;
        double withoutEitherUpper = withoutFirstUpper + firstLower * secondUpper;
        return withoutEitherUpper + firstLower * secondLower;
    }

    private static double upperHalf(double value) {
        double scaled = SPLITS_INTO_HALVES * value;
        double rest = scaled - value;
        return scaled - rest;
    }
}
