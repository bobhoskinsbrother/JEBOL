package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class IsComplementedNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "complement?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value", Set.of(BitsetValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> LogicValue.of(
                ((BitsetValue) arguments.get(0)).isComplemented());
    }
}
