package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.HaltRequested;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class HaltNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "halt";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.tellWatcherOfHalt();
            throw new HaltRequested();
        };
    }
}
