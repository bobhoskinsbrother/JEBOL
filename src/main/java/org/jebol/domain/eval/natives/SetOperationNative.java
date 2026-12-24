package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Combining;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;
import org.jebol.domain.value.sets.SetOperation;

import java.util.List;
import java.util.Set;

public abstract class SetOperationNative extends DefaultNative {

    private static final Set<Datatype> SET = Set.of(
            BitsetValue.TYPE, TypesetValue.TYPE, StringValue.TYPE, MapValue.TYPE, BlockValue.TYPE);

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("first", SET),
                Parameter.of("second", SET),
                Parameter.belongTo("skip", "size", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case", "skip");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> Combining.sets(
                arguments.get(0), arguments.get(1),
                SetOperation.findOperationNamed(nativeName()).orElseThrow(),
                refinements.contains("case"),
                refinementArgument("skip", 0, arguments, refinements));
    }
}
