package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.crypto.ReleasableKey;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class ReleaseNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "release";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("handle", Set.of(HandleValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            HandleValue handle = (HandleValue) arguments.get(0);
            if (handle.payload() instanceof JavaObjectValue carried) {
                carried.held()
                        .filter(ReleasableKey.class::isInstance)
                        .map(ReleasableKey.class::cast)
                        .ifPresent(ReleasableKey::release);
            }
            return LogicValue.of(handle.isContext());
        };
    }
}
