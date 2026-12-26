package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class UtfNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "utf?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("data", Set.of(BinaryValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                IntegerValue.of(((BinaryValue) arguments.get(0)).findByteOrderMark());
    }
}
