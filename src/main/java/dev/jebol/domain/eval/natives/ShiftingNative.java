package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.Value;

import java.util.List;

public abstract class ShiftingNative extends ArithmeticNative {

    protected abstract long moveBy(long bits, long places);

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWholeNumbers("value", "bits");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            long bits = requireInteger(arguments.get(0));
            long places = requireInteger(arguments.get(1));
            return IntegerValue.of(places < 0 ? bits : moveBy(bits, places));
        };
    }

    private static long requireInteger(Value given) {
        if (given instanceof IntegerValue(long magnitude)) {
            return magnitude;
        }
        throw Raised.of(EvaluationFailure.EXPECT_VAL, SetWordValue.of(IntegerValue.TYPE.literalSpelling()), given);
    }
}
