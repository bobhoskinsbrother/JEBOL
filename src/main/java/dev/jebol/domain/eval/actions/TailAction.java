package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.Value;

public class TailAction extends SeriesOrFileAction {

    public TailAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "tail";
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case PortValue port when port.isAFile() ->
                    findFileBehind(port, evaluator).movedToEnd();
            case RebolSeries series -> series.tail();
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
