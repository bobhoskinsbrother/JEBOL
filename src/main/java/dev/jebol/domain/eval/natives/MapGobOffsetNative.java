package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.ScreenPort;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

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
