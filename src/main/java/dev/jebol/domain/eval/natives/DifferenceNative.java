package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Combining;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;
import dev.jebol.domain.value.sets.SetOperation;

import java.util.List;
import java.util.Set;

public class DifferenceNative extends DefaultNative {

    private static final Set<Datatype> TAKES_DIFFERENCE = Set.of(
            BitsetValue.TYPE, TypesetValue.TYPE, StringValue.TYPE, MapValue.TYPE,
            BlockValue.TYPE, DateValue.TYPE);

    @Override
    public String nativeName() {
        return "difference";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("first", TAKES_DIFFERENCE),
                Parameter.of("second", TAKES_DIFFERENCE),
                Parameter.belongTo("skip", "size", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case", "skip");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value first = arguments.get(0);
            Value second = arguments.get(1);
            if (first instanceof DateValue || second instanceof DateValue) {
                return requireDate(first).measureSpanTo(requireDate(second));
            }
            return Combining.sets(first, second,
                    SetOperation.findOperationNamed(nativeName()).orElseThrow(),
                    refinements.contains("case"),
                    refinementArgument("skip", 0, arguments, refinements));
        };
    }

    private static DateValue requireDate(Value given) {
        if (given instanceof DateValue date) {
            return date;
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, given);
    }
}
