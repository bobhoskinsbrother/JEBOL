package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.List;

public abstract class MinOrMaxNative extends DefaultNative {

    protected abstract boolean wantsLarger();

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("value1", "value2");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                chooseOneWanted(arguments.get(0), arguments.get(1));
    }

    private Value chooseOneWanted(Value left, Value right) {
        if (left instanceof PairValue || right instanceof PairValue) {
            PairValue ours = readAsPair(left);
            PairValue theirs = readAsPair(right);
            return PairValue.of(
                    chooseHalfWanted(ours.x(), theirs.x()), chooseHalfWanted(ours.y(), theirs.y()));
        }
        boolean firstIsAtLeastSecond =
                Comparison.holds(left, right, Comparison.Strictness.GREATER_OR_EQUAL);
        return firstIsAtLeastSecond == wantsLarger() ? left : right;
    }

    private static PairValue readAsPair(Value given) {
        return switch (given) {
            case PairValue pair -> pair;
            case IntegerValue(long magnitude) -> PairValue.of(magnitude, magnitude);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        };
    }

    private double chooseHalfWanted(double ours, double theirs) {
        return wantsLarger() ? Math.max(ours, theirs) : Math.min(ours, theirs);
    }
}
