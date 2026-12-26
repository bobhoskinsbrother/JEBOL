package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class DidNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "did";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(arguments.get(0).isTruthy());
    }
}
