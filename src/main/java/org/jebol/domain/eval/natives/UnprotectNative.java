package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.security.PolicyAccess;
import org.jebol.domain.eval.security.PolicyClass;
import org.jebol.domain.value.Protection;
import org.jebol.domain.value.Value;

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
