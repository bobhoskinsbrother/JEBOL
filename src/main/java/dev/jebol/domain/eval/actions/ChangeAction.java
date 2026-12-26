package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.SeriesChange;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TypesetValue;

import java.util.List;
import java.util.Set;

public class ChangeAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "change";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.of("value", TypesetValue.ANY_TYPE.members()),
                Parameter.belongTo("part", "range", listPartLimitTypes()),
                Parameter.belongTo("dup", "count", listDuplicateCountTypes()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part", "only", "dup");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> new SeriesChange(
                arguments.get(1), refinements,
                refinementArgument("part", 0, arguments, refinements),
                refinementArgument("dup", 0, arguments, refinements))
                .change(arguments.get(0));
    }
}
