package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Set;

public class CancelNative extends BackgroundNative {

    public CancelNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "cancel";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("name", Set.of(WordValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> askBackground(evaluator,
                grantedSchedulingService(),
                background -> LogicValue.of(background.cancel(((AnyWordValue) arguments.getFirst()).spelling())));
    }
}
