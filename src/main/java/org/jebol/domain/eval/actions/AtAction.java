package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Arithmetic;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;

public class AtAction extends SeriesOrFileAction {

    private static final boolean ROWS_COUNT_FROM_ONE = true;

    private static final int WHERE_IT_STANDS_IS_ONE = 1;

    public AtAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "at";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.of("index", listOffsetTypes()));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value index = arguments.get(1);
            return switch (arguments.get(0)) {
                case PortValue port when port.isAFile() -> findFileBehind(port, evaluator)
                        .moveTo((long) Arithmetic.asMagnitude(index) - WHERE_IT_STANDS_IS_ONE);
                case RebolSeries series -> series.skip(countStepsAlong(series, index));
                case Value anythingElse -> refuseDatatype(anythingElse);
            };
        };
    }

    private long countStepsAlong(RebolSeries series, Value index) {
        long counted = series.countStepsTo(index, ROWS_COUNT_FROM_ONE);
        return counted > 0 || series instanceof GobValue ? counted - WHERE_IT_STANDS_IS_ONE : counted;
    }
}
