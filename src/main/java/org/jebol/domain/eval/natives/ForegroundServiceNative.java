package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.HostService;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.StringValue;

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
                    if (arguments.getFirst() instanceof StringValue purpose) {
                        background.keepRunning(purpose.text());
                    } else {
                        background.stopKeepingRunning();
                    }
                    return arguments.getFirst();
                });
    }
}
