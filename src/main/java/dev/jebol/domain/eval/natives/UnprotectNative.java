package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.value.Protection;
import dev.jebol.domain.value.Value;

import java.util.Optional;
import java.util.Set;

public class UnprotectNative extends ProtectingNative {

    @Override
    public String nativeName() {
        return "unprotect";
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("deep", "words", "values");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value target = arguments.get(0);
            evaluator.policies().require(PolicyClass.PROTECT, PolicyAccess.READ, Optional.of(target));
            changeProtection(target, Protection.OPEN, refinements, evaluator, context);
            return target;
        };
    }
}
