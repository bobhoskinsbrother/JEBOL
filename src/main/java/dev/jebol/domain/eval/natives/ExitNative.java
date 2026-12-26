package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.ReturnSignal;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;

import java.util.List;

public class ExitNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "exit";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw new ReturnSignal(UnsetValue.unset());
        };
    }
}
