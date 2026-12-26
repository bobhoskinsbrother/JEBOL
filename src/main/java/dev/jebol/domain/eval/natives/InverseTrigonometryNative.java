package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public abstract class InverseTrigonometryNative extends ArithmeticNative {

    protected abstract double measureRadiansFor(double ratio);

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
        return (arguments, evaluator, context, refinements) -> {
            double angle = measureRadiansFor(Comparison.asDouble(arguments.get(0)));
            return DecimalValue.of(refinements.contains("radians")
                    ? angle
                    : Math.toDegrees(angle));
        };
    }
}
