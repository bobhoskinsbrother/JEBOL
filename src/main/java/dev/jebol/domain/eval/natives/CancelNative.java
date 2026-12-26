package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.WordValue;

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
                background -> LogicValue.of(background.cancel(((AnyWordValue) arguments.get(0)).spelling())));
    }
}
