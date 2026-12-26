package dev.jebol.domain.eval.bincode;

final class HalfFloats {

    private static final int SIGN = 0x8000;
    private static final int NOT_A_NUMBER = 0x7E00;
    private static final int INFINITY = 0x7C00;
    private static final int LARGEST = 0x7BFF;
    private static final int LARGEST_EXPONENT = 15;
    private static final int SMALLEST_EXPONENT = -14;
    private static final int EXPONENT_BIAS = 15;
    private static final int HALF_FRACTION_BITS = 10;
    private static final int FRACTION_BITS_DROPPED = 13;
    private static final int FLOAT_FRACTION = 0x7F_FFFF;
    private static final int FLOAT_HIDDEN_BIT = 0x80_0000;

    private HalfFloats() {
    }

    static int cutToHalf(float number) {
        if (Float.isNaN(number)) {
            return NOT_A_NUMBER;
        }
        int bits = Float.floatToRawIntBits(number);
        return (bits >>> 16) & SIGN | cutMagnitude(Math.abs(number), bits & FLOAT_FRACTION);
    }

    private static int cutMagnitude(float magnitude, int fraction) {
        if (Float.isInfinite(magnitude)) {
            return INFINITY;
        }
        int exponent = Math.getExponent(magnitude);
        if (exponent > LARGEST_EXPONENT) {
            return LARGEST;
        }
        if (exponent >= SMALLEST_EXPONENT) {
            return (exponent + EXPONENT_BIAS) << HALF_FRACTION_BITS | fraction >>> FRACTION_BITS_DROPPED;
        }
        int dropped = FRACTION_BITS_DROPPED + SMALLEST_EXPONENT - exponent;
        return dropped < Integer.SIZE ? (fraction | FLOAT_HIDDEN_BIT) >>> dropped : 0;
    }

    static float asFloat(short half) {
        int bits = half & 0xFFFF;
        int exponent = ((bits & 0x7C00) >>> 10) - 15;
        int significand = bits & 0x03FF;
        if (exponent == -15) {
            float magnitude = 0x1p-24f * significand;
            return (bits & 0x8000) != 0 ? -magnitude : magnitude;
        }
        if (exponent == 16) {
            return significand == 0
                    ? (((bits & 0x8000) != 0) ? Float.NEGATIVE_INFINITY : Float.POSITIVE_INFINITY)
                    : Float.intBitsToFloat((bits & 0x8000) << 16 | 0x7FC0_0000 | (significand << 13));
        }
        return Float.intBitsToFloat((bits & 0x8000) << 16
                | ((exponent + 127) << 23)
                | (significand << 13));
    }
}
