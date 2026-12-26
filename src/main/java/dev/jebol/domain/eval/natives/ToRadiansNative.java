package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class ToRadiansNative extends ArithmeticNative {

    static final double DEGREES_IN_HALF_TURN = 180.0;

    @Override
    public String nativeName() {
        return "to-radians";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWholeNumbersAndDecimals("degrees");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> DecimalValue.of(
                Comparison.asDouble(arguments.get(0)) * Math.PI / DEGREES_IN_HALF_TURN);
    }
}
