package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class UnsavedWorkNative extends NavigationNative {

    public UnsavedWorkNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "unsaved-work";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("flag", Set.of(LogicValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            LogicValue flag = (LogicValue) arguments.get(0);
            requireNavigation(evaluator).guardLeaving(flag.truth());
            return flag;
        };
    }
}
