package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class IndexAction extends SeriesOrFileAction {

    private static final int COUNTING_FROM_ONE = 1;

    public IndexAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "index?";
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
            case NoneValue nothing -> nothing;
            case ImageValue picture when refinements.contains("xy") ->
                    picture.findWhereItStands(COUNTING_FROM_ONE);
            case PortValue port when port.isAFile() -> IntegerValue.of(
                    findFileBehind(port, evaluator).position() + COUNTING_FROM_ONE);
            case GobValue gob -> IntegerValue.of(gob.positionCountedAsUnsigned());
            case ImageValue picture -> IntegerValue.of(picture.clampToTail().index());
            case RebolSeries series -> IntegerValue.of(series.index());
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }
}
