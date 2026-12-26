package dev.jebol.domain.eval.actions;

import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;

import java.util.Set;

final class DecimalRounding {

    private static final int SIGNIFICAND_BITS = 53;
    private static final int SUBNORMAL_EXPONENT = -1022;
    private static final int SUBNORMAL_LIFT = 54;
    private static final long HALF_TOLERANCE_IN_ULPS = 10;
    private static final double HALF = 0.5;
    private static final double EVEN_PERIOD = 2.0;

    private DecimalRounding() {
    }

    static double round(double number, Set<String> refinements, double givenScale) {
        if (givenScale == 0.0) {
            return number;
        }
        double scale = Math.abs(givenScale);
        if (scale < Math.scalb(Math.abs(number), -SIGNIFICAND_BITS)) {
            return number;
        }
        if (scale >= 1.0) {
            double whole = roundWhole(number / scale, refinements);
            double rounded = whole * scale;
            if (Double.isInfinite(rounded)) {
                throw Raised.of(EvaluationFailure.OVERFLOW);
            }
            return rounded;
        }
        int exponent = frexpExponent(scale);
        double divisor = scale;
        double scaled = number;
        int restored = 0;
        if (exponent <= SUBNORMAL_EXPONENT) {
            divisor = Math.scalb(scale, -exponent);
            scaled = Math.scalb(number, exponent);
            restored = exponent;
        }
        double inverse = 1.0 / divisor;
        double whole = roundWhole(scaled * inverse, refinements);
        return Math.scalb(whole / inverse, restored);
    }

    private static double roundWhole(double number, Set<String> refinements) {
        if (refinements.contains("floor")) {
            return Math.floor(number);
        }
        if (refinements.contains("down")) {
            return truncate(number);
        }
        if (refinements.contains("ceiling")) {
            return Math.ceil(number);
        }
        long fromHalf = Double.doubleToRawLongBits(Math.abs(number))
                - Double.doubleToRawLongBits(Math.floor(Math.abs(number)) + HALF);
        if (fromHalf < -HALF_TOLERANCE_IN_ULPS) {
            return truncate(number);
        }
        if (fromHalf > HALF_TOLERANCE_IN_ULPS) {
            return awayFromZero(number);
        }
        if (refinements.contains("even")) {
            return Math.abs(number) % EVEN_PERIOD < 1.0 ? truncate(number) : awayFromZero(number);
        }
        if (refinements.contains("half-down")) {
            return truncate(number);
        }
        if (refinements.contains("half-ceiling")) {
            return Math.ceil(number);
        }
        return awayFromZero(number);
    }

    private static double truncate(double number) {
        return Math.copySign(Math.floor(Math.abs(number)), number < 0.0 ? -1.0 : 1.0);
    }

    private static double awayFromZero(double number) {
        return Math.copySign(Math.ceil(Math.abs(number)), number < 0.0 ? -1.0 : 1.0);
    }

    private static int frexpExponent(double positive) {
        if (positive < Double.MIN_NORMAL) {
            return Math.getExponent(Math.scalb(positive, SUBNORMAL_LIFT)) + 1 - SUBNORMAL_LIFT;
        }
        return Math.getExponent(positive) + 1;
    }
}
