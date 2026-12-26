package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.QuitRequested;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class QuitNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "quit";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.belongTo("return", "value", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("return", "now");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw new QuitRequested(refinementArgument("return", 0, arguments, refinements)
                    .filter(this::isSomethingOtherThanNone)
                    .orElse(UnsetValue.unset()));
        };
    }

    private boolean isSomethingOtherThanNone(Value carried) {
        return !(carried instanceof NoneValue);
    }
}
