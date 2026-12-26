package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.UnsetValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class BrowseNative extends WindowNative {

    public BrowseNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "browse";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("url", Set.of(UrlValue.TYPE, FileValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            evaluator.policies().require(PolicyClass.BROWSE, PolicyAccess.EXECUTE, Optional.of(arguments.get(0)));
            return runThroughWindows(() -> {
                if (arguments.get(0) instanceof AnyStringValue target
                        && !evaluator.ports().windows().browse(target.text())) {
                    return NoneValue.none();
                }
                return UnsetValue.unset();
            });
        };
    }
}
