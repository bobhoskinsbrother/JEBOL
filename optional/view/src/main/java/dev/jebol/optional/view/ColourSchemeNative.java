package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.WordValue;

import java.util.List;

public class ColourSchemeNative extends ScreenNative {

    public ColourSchemeNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "colour-scheme?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            return WordValue.of(evaluator.ports().screen().colourScheme().word());
        };
    }
}
