package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.Value;

public class HeadAction extends SeriesOrFileAction {

    private static final long FIRST_BYTE = 0;

    public HeadAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "head";
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case PortValue port when port.isAFile() ->
                    findFileBehind(port, evaluator).moveTo(FIRST_BYTE);
            case RebolSeries series -> series.head();
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
