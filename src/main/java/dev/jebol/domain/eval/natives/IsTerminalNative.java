package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class IsTerminalNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "tty?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(evaluator.ports().console().isATerminal());
    }
}
