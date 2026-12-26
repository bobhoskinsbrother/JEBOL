package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;

public abstract class ComparisonNative extends DefaultNative {

    protected abstract Comparison.Strictness strictness();

    protected abstract boolean answersYesWhenItHolds();

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> LogicValue.of(
                answersYesWhenItHolds()
                        == Comparison.holds(arguments.get(0), arguments.get(1), strictness()));
    }
}
