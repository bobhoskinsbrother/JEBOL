package org.jebol.domain.eval.natives;

public class SineNative extends TrigonometryNative {

    @Override
    public String nativeName() {
        return "sine";
    }

    @Override
    protected double foldDegrees(double degrees) {
        return Math.abs(degrees) > QUARTER_CIRCLE
                ? (degrees < 0 ? -HALF_CIRCLE : HALF_CIRCLE) - degrees
                : degrees;
    }

    @Override
    protected double ratioOf(double radians) {
        double answered = Math.sin(radians);
        return Math.abs(answered) < Math.ulp(1.0) ? 0.0 : answered;
    }
}
