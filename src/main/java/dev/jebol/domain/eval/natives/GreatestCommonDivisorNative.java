package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class GreatestCommonDivisorNative extends WholeNumberNative {

    @Override
    public String nativeName() {
        return "gcd";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWholeNumbers("first", "second");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> IntegerValue.of(
                findGreatestDivisorSharedBy(wholeNumberFrom(arguments.get(0)),
                        wholeNumberFrom(arguments.get(1))));
    }
}
