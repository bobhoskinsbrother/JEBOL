package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BitsetValue;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

import java.util.List;

public class IsTailAction extends SeriesOrFileAction {

    public IsTailAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "tail?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series", TypesetValue.SERIES.membersAnd(
                GobValue.TYPE, PortValue.TYPE, BitsetValue.TYPE, TypesetValue.TYPE, MapValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case PortValue port when port.isAFile() ->
                    LogicValue.of(findFileBehind(port, evaluator).atItsEnd());
            case Value anythingElse -> LogicValue.of(anythingElse.atTail());
        };
    }
}
