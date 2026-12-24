package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.ArithmeticNative;
import org.jebol.domain.value.Parameter;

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
