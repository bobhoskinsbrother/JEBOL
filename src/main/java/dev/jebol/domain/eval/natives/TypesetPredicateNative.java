package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TypesetValue;

import java.util.List;

public abstract class TypesetPredicateNative extends DefaultNative {

    protected abstract TypesetValue asked();

    @Override
    public String nativeName() {
        return asked().spelling().orElseThrow() + "?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(asked().holds(arguments.get(0).datatype()));
    }
}
