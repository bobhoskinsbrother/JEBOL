package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.ScreenPort;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class MapGobOffsetNative extends GobMappingNative {

    @Override
    public String nativeName() {
        return "map-gob-offset";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("gob", Set.of(GobValue.TYPE)),
                Parameter.of("xy", Set.of(PairValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("reverse");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            GobValue from = (GobValue) arguments.get(0);
            PairValue point = (PairValue) arguments.get(1);
            return refinements.contains("reverse")
                    ? mapOutwards(from, point, evaluator.ports().screen())
                    : mapInwards(from, point);
        };
    }

    private Value mapOutwards(GobValue from, PairValue point, ScreenPort screen) {
        GobValue reached = from;
        double addedX = point.x();
        double addedY = point.y();
        for (int depth = 0; depth < DEEPEST_GOB_WALK && reached.storage().parent() != null
                && !screen.isShowingWindow(reached); depth++) {
            addedX += reached.storage().offset().x();
            addedY += reached.storage().offset().y();
            reached = new GobValue(reached.storage().parent(), 1);
        }
        return pairGobWithPoint(reached, PairValue.of(addedX, addedY));
    }
}
