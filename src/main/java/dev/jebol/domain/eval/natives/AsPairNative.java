package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class AsPairNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "as-pair";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsOnlyNumbers("x", "y");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> PairValue.of(
                Comparison.asDouble(arguments.get(0)), Comparison.asDouble(arguments.get(1)));
    }
}
