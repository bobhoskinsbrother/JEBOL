package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class IsWildcardNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "wildcard?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("path", Set.of(FileValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> LogicValue.of(
                ((AnyStringValue) arguments.get(0)).text().chars()
                        .anyMatch(letter -> letter == '*' || letter == '?'));
    }
}
