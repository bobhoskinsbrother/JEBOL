package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class IndexzAction extends SeriesOrFileAction {

    private static final int COUNTING_FROM_NOUGHT = 0;

    private static final int HEAD_IS_ONE = 1;

    public IndexzAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "indexz?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series", somewhereToStand()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("xy");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case ImageValue picture when refinements.contains("xy") ->
                    picture.findWhereItStands(COUNTING_FROM_NOUGHT);
            case PortValue port when port.isAFile() ->
                    IntegerValue.of(findFileBehind(port, evaluator).position());
            case GobValue gob -> IntegerValue.of(Integer.toUnsignedLong(gob.index() - HEAD_IS_ONE));
            case ImageValue picture -> IntegerValue.of(picture.clampToTail().index() - HEAD_IS_ONE);
            case RebolSeries series -> IntegerValue.of(series.index() - HEAD_IS_ONE);
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
