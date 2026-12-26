package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;

import java.util.List;

public class GoBackNative extends NavigationNative {

    public GoBackNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "go-back";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            requireNavigation(evaluator).goBack();
            return UnsetValue.unset();
        };
    }
}
