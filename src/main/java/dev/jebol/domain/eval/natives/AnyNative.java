package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class AnyNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "any";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("block", Set.of(BlockValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyBlockValue at = (AnyBlockValue) arguments.get(0);
            while (!at.atTail()) {
                Evaluator.Step step = evaluator.evaluateNextOrRaise(at, context);
                at = at.atIndex(step.nextIndex());
                if (step.metEndMarker()) {
                    return arguments.get(0);
                }
                if (!(step.value() instanceof UnsetValue) && step.value().isTruthy()) {
                    return step.value();
                }
            }
            return NoneValue.none();
        };
    }
}
