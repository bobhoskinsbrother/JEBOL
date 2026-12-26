package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;

import java.util.List;
import java.util.Set;

public class InitTopWindowNative extends ScreenNative {

    public InitTopWindowNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "init-top-window";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("gob", Set.of(GobValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            if (!(arguments.get(0) instanceof GobValue root)) {
                return refuseArgument(arguments.get(0), "gob");
            }
            evaluator.ports().screen().takeAsRoot(root);
            return UnsetValue.unset();
        };
    }
}
