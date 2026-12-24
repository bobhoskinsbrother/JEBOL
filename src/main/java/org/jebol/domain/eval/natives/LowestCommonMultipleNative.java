package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Raised;

import java.util.List;

public class LowestCommonMultipleNative extends WholeNumberNative {

    @Override
    public String nativeName() {
        return "lcm";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWholeNumbers("first", "second");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            long first = wholeNumberFrom(arguments.get(0));
            long second = wholeNumberFrom(arguments.get(1));
            long divisor = findGreatestDivisorSharedBy(first, second);
            return IntegerValue.of(divisor == 0 ? 0 : multiplyWithinRange(first / divisor, second));
        };
    }

    private static long multiplyWithinRange(long first, long second) {
        try {
            return Math.multiplyExact(first, second);
        } catch (ArithmeticException tooLarge) {
            throw Raised.of(EvaluationFailure.OVERFLOW);
        }
    }
}
