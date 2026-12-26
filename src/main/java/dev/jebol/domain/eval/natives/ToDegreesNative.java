package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class ToDegreesNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "to-degrees";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWholeNumbersAndDecimals("radians");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> DecimalValue.of(
                Comparison.asDouble(arguments.get(0)) * ToRadiansNative.DEGREES_IN_HALF_TURN / Math.PI);
    }
}
