package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

public class IsPastAction extends SeriesOrFileAction {

    public IsPastAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "past?";
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case PortValue port when port.isAFile() ->
                    LogicValue.of(findFileBehind(port, evaluator).pastItsEnd());
            case ImageValue picture -> refuseDatatype(picture);
            case RebolSeries series -> LogicValue.of(series.isPastEnd());
            case Value anythingElse -> refuseArgument(anythingElse, "series");
        };
    }
}
