package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class IsPositiveNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "positive?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAllNumbers("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> LogicValue.of(
                arguments.get(0) instanceof PairValue pair
                        ? pair.holdsForBothHalves(half -> half > 0)
                        : Comparison.asDouble(arguments.get(0)) > 0);
    }
}
