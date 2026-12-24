package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;

public class FirstPlusNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "first+";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("word"));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            ContextSlot slot = findSlotNamedBy(arguments.get(0));
            if (slot.value() instanceof BitsetValue characters) {
                return LogicValue.of(characters.holds(1));
            }
            if (!(slot.value() instanceof RebolSeries series) || series instanceof HashValue) {
                throw Raised.of(EvaluationFailure.INVALID_ARG,
                        WordValue.of(((AnyWordValue) arguments.get(0)).spelling()));
            }
            Value first = series.pick(1);
            if (!series.atTail()) {
                slot.setBeneathAnyProtection(series.atIndex(series.index() + 1));
            }
            return first;
        };
    }

    private ContextSlot findSlotNamedBy(Value given) {
        if (!(given instanceof AnyWordValue word)
                || !word.isBound()
                || !word.binding().contains(word.canonical())) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        }
        return word.binding().findSlotFor(word.canonical());
    }
}
