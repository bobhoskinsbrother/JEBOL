package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;

import java.util.List;
import java.util.Set;

public class AsciiHostNative extends HostNative {

    public AsciiHostNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "ascii-host";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("host", Set.of(StringValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.NETWORK);
            String written = ((AnyStringValue) arguments.get(0)).text();
            return StringValue.of(evaluator.ports().network().asciiHostName(written).orElse(written));
        };
    }
}
