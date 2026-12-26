package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;

import java.util.List;

public class XtestNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "xtest";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        };
    }
}
