package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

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
