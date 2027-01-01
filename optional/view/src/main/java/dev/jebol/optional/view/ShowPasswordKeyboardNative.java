package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;

import java.util.List;
import java.util.Set;

public class ShowPasswordKeyboardNative extends ScreenNative {

    public ShowPasswordKeyboardNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "show-password-keyboard";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("gob", Set.of(GobValue.TYPE)),
                Parameter.of("holds-text", Set.of(LogicValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            GobValue attached = (GobValue) arguments.get(0);
            boolean holdsText = arguments.get(1).isTruthy();
            runThroughScreen(() -> evaluator.ports().screen().showPasswordKeyboard(attached, holdsText));
            return UnsetValue.unset();
        };
    }
}
