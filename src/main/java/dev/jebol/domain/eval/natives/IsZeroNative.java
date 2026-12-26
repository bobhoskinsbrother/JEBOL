package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.BitsetActions;
import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.Arrays;
import java.util.List;

public class IsZeroNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "zero?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(isZeroForType(arguments.get(0)));
    }

    private boolean isZeroForType(Value value) {
        return switch (value) {
            case BitsetValue members -> new BitsetActions(members).isEmptySet();
            case PairValue(double x, double y) -> x == 0 && y == 0;
            case TupleValue segments -> Arrays.stream(segments.segments())
                    .allMatch(part -> part == 0);
            case CharacterValue(int codepoint) -> codepoint == 0;
            case TimeValue(long nanoseconds) -> nanoseconds == 0;
            case MoneyValue amount -> amount.asDeci().isZero();
            default -> Comparison.isNumeric(value) && Comparison.asDouble(value) == 0.0;
        };
    }
}
