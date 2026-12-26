package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;

public class IsSelflessNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "selfless?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("context"));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(isSelfless(arguments.get(0)));
    }

    private static boolean isSelfless(Value asked) {
        return switch (asked) {
            case AnyWordValue word when !word.isBound() ->
                    throw Raised.of(EvaluationFailure.NOT_DEFINED, word);
            case AnyWordValue word -> word.binding().isSelfless();
            case ObjectValue(Context fields) -> fields.isSelfless();
            default -> false;
        };
    }
}
