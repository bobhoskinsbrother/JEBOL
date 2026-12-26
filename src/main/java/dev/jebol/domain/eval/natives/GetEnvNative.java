package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

public class GetEnvNative extends EnvironmentNative {

    public GetEnvNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "get-env";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("name", acceptVariablesName()));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.ENVIRONMENT);
            Value name = endAtZeroCharacter(arguments.get(0));
            evaluator.policies().require(PolicyClass.ENVR, PolicyAccess.READ, Optional.of(name));
            return runThroughFileSystem(() -> {
                String held = evaluator.ports().environment().valueOf(readVariableNamedBy(name));
                return held == null ? NoneValue.none() : StringValue.of(held);
            });
        };
    }
}
