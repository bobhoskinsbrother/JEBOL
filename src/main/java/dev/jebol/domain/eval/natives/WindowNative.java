package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.host.WindowPort;
import dev.jebol.domain.host.ServiceRefusal;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public abstract class WindowNative extends HostNative {

    private static final String NO_SERVICE = "no-service";

    protected WindowNative(GrantedServices granted) {
        super(granted);
    }

    protected Value waitForOperator(Evaluator evaluator, Supplier<Value> operation) {
        Value answer = runThroughWindows(operation);
        evaluator.haltIfRunIsOver();
        return answer;
    }

    protected Value runThroughWindows(Supplier<Value> operation) {
        try {
            return operation.get();
        } catch (WindowPort.Denied denied) {
            throw refuseForHost(denied.errorId(), denied.getMessage());
        }
    }

    protected Raised refuseForHost(String errorId, String because) {
        String reason = errorId.equals(NO_SERVICE)
                ? because + ", which is "
                        + ServiceRefusal.NOT_PRESENT.name().toLowerCase(Locale.ROOT).replace('_', ' ')
                : because;
        return new Raised(ErrorValue.of(ErrorCategory.ACCESS, errorId, reason, StringValue.of(reason)));
    }

    protected Optional<String> textGivenFor(String refinement, List<Value> arguments, Set<String> refinements) {
        return refinementArgument(refinement, 0, arguments, refinements)
                .filter(AnyStringValue.class::isInstance)
                .map(given -> ((AnyStringValue) given).text());
    }
}
