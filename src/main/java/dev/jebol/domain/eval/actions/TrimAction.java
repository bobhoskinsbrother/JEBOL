package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class TrimAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "trim";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("series", TypesetValue.SERIES.membersAnd(
                        ObjectValue.TYPE, ErrorValue.TYPE, ModuleValue.TYPE)),
                Parameter.belongTo("with", "characters", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("head", "tail", "auto", "lines", "all", "with");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> arguments.get(0).trim(
                new Trimming(refinements, refinementArgument("with", 0, arguments, refinements)));
    }
}
