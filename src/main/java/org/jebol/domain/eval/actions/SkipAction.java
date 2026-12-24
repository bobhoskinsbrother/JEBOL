package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Arithmetic;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;

public class SkipAction extends SeriesOrFileAction {

    private static final boolean ROWS_COUNT_FROM_NOUGHT = false;

    public SkipAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "skip";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.of("offset", listOffsetTypes()));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value offset = arguments.get(1);
            return switch (arguments.get(0)) {
                case PortValue port when port.isAFile() -> findFileBehind(port, evaluator)
                        .moveBy((long) Arithmetic.asMagnitude(offset));
                case RebolSeries series -> series.skip(countStepsAlong(series, offset));
                case Value anythingElse -> refuseDatatype(anythingElse);
            };
        };
    }

    private long countStepsAlong(RebolSeries series, Value offset) {
        long steps = series.countStepsTo(offset, ROWS_COUNT_FROM_NOUGHT);
        return offset instanceof LogicValue ? steps - 1 : steps;
    }
}
