package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Combining;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.MapValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.sets.SetOperation;

import java.util.List;
import java.util.Set;

public class UniqueNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "unique";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("set1", Set.of(BlockValue.TYPE, StringValue.TYPE,
                        BitsetValue.TYPE, TypesetValue.TYPE, MapValue.TYPE)),
                Parameter.belongTo("skip", "size", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("case", "skip");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> Combining.sets(
                arguments.get(0), arguments.get(0),
                SetOperation.findOperationNamed("union").orElseThrow(),
                refinements.contains("case"),
                refinementArgument("skip", 0, arguments, refinements));
    }
}
