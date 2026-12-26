package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class PrimeNative extends WholeNumberNative {

    @Override
    public String nativeName() {
        return "prime?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWholeNumbers("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> LogicValue.of(
                hasNoDivisorBelowItsSquareRoot(wholeNumberFrom(arguments.get(0))));
    }

    private boolean hasNoDivisorBelowItsSquareRoot(long candidate) {
        if (candidate < 2) {
            return false;
        }
        for (long divisor = 2; divisor * divisor <= candidate; divisor++) {
            if (candidate % divisor == 0) {
                return false;
            }
        }
        return true;
    }
}
