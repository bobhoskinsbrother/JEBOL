package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.Navigation;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class CurrentPlaceNative extends NavigationNative {

    private static final String REFUSED = "refused";

    public CurrentPlaceNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "current-place";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.ofRefinement(REFUSED));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of(REFUSED);
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Navigation navigation = requireNavigation(evaluator);
            return refinements.contains(REFUSED)
                    ? navigation.refusedAddress().<Value>map(StringValue::of).orElseGet(NoneValue::none)
                    : navigation.current().asBlock();
        };
    }
}
