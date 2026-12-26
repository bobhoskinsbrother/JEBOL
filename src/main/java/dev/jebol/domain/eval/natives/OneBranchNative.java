package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public abstract class OneBranchNative extends BranchingNative {

    protected abstract boolean runsOnTruthy();

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("condition", "branch");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                arguments.get(0).isTruthy() == runsOnTruthy()
                        ? takeBranch(arguments.get(1), evaluator, context, refinements)
                        : NoneValue.none();
    }
}
