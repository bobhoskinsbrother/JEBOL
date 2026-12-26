package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.ValueHash;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class HashNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "hash";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value"));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                IntegerValue.of(new ValueHash(evaluator.symbols()).of(arguments.get(0)));
    }
}
