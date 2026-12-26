package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

public class IsHeadAction extends SeriesOrFileAction {

    public IsHeadAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "head?";
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case PortValue port when port.isAFile() ->
                    LogicValue.of(findFileBehind(port, evaluator).atItsHead());
            case RebolSeries series -> LogicValue.of(series.atHead());
            case Value anythingElse -> refuseArgument(anythingElse, "series");
        };
    }
}
