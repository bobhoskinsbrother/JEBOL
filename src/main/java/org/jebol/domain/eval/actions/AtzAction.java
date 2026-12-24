package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Arithmetic;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class AtzAction extends SeriesOrFileAction {

    private static final boolean ROWS_COUNT_FROM_NOUGHT = false;

    public AtzAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "atz";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.of("position", Set.of(IntegerValue.TYPE, PairValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value position = arguments.get(1);
            return switch (arguments.get(0)) {
                case PortValue port when port.isAFile() -> findFileBehind(port, evaluator)
                        .moveTo((long) Arithmetic.asMagnitude(position));
                case RebolSeries series -> series.skip(series.countStepsTo(position, ROWS_COUNT_FROM_NOUGHT));
                case Value anythingElse -> refuseArgument(anythingElse, "series");
            };
        };
    }
}
