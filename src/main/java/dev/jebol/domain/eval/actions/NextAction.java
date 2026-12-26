package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.Value;

public class NextAction extends SeriesOrFileAction {

    private static final long ONE_STEP = 1;

    public NextAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "next";
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case PortValue port when port.isAFile() ->
                    findFileBehind(port, evaluator).moveBy(ONE_STEP);
            case GobValue gob -> gob.atTail() ? gob : gob.skip(ONE_STEP);
            case RebolSeries series -> series.atClamped(series.index() + ONE_STEP);
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
