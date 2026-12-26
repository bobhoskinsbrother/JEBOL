package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;

import java.util.List;
import java.util.Set;

public class ForegroundServiceNative extends BackgroundNative {

    public ForegroundServiceNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "foreground-service";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("purpose", Set.of(StringValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> askBackground(evaluator,
                HostService.FOREGROUND_SERVICE, background -> {
                    if (arguments.get(0) instanceof StringValue purpose) {
                        background.keepRunning(purpose.text());
                    } else {
                        background.stopKeepingRunning();
                    }
                    return arguments.get(0);
                });
    }
}
