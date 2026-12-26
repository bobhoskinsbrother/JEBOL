package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Arithmetic;

public class TangentNative extends TrigonometryNative {

    @Override
    public String nativeName() {
        return "tangent";
    }

    @Override
    protected double foldDegrees(double degrees) {
        return Math.abs(degrees) > QUARTER_CIRCLE
                ? degrees + (degrees < 0 ? HALF_CIRCLE : -HALF_CIRCLE)
                : degrees;
    }

    @Override
    protected double ratioOf(double radians) {
        if (Arithmetic.areNearlySame(Math.abs(radians), Math.PI / 2.0)) {
            return radians < 0 ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }
        return Math.tan(radians);
    }
}
