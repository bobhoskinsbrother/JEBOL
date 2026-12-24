package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;

public abstract class SteppingNative extends DefaultNative {

    protected abstract int step();

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteLiterally("word"));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            ContextSlot slot = ((AnyWordValue) arguments.get(0)).findBoundSlot();
            Value before = slot.value();
            slot.setValue(step(before, arguments.get(0)));
            return before;
        };
    }

    private Value step(Value before, Value word) {
        return switch (before) {
            case IntegerValue whole -> IntegerValue.of(whole.magnitude() + step());
            case CharacterValue letter -> letter.calculate(IntegerValue.of(step()), new Add());
            case RebolSeries series when !(series instanceof GobValue) -> series.atClamped(series.index() + step());
            case DecimalValue number -> DecimalValue.of(number.quantity() + step());
            case BitsetValue members -> members;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, word);
        };
    }
}
