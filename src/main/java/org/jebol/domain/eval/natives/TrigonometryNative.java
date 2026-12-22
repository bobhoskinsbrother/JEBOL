package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.ArithmeticNative;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public abstract class TrigonometryNative extends ArithmeticNative {

    protected static final double QUARTER_CIRCLE = 90.0;
    protected static final double HALF_CIRCLE = 180.0;
    private static final double FULL_CIRCLE = 360.0;

    protected abstract double ratioOf(double radians);

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsOnlyNumbers("value");
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("radians");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                DecimalValue.of(ratioOf(convertToRadians(arguments.get(0), refinements)));
    }

    private double convertToRadians(Value angle, Set<String> refinements) {
        double given = Comparison.asDouble(angle);
        return refinements.contains("radians") ? given : foldDegrees(turnToHalfCircle(given)) * Math.PI / HALF_CIRCLE;
    }

    protected double foldDegrees(double degrees) {
        return degrees;
    }

    private static double turnToHalfCircle(double degrees) {
        double within = degrees % FULL_CIRCLE;
        return Math.abs(within) > HALF_CIRCLE
                ? within + (within < 0 ? FULL_CIRCLE : -FULL_CIRCLE)
                : within;
    }
}
