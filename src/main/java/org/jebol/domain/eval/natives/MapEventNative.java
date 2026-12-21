package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.EventValue;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class MapEventNative extends GobMappingNative {

    @Override
    public String nativeName() {
        return "map-event";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("event", Set.of(EventValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                mapEvent((EventValue) arguments.get(0));
    }

    private Value mapEvent(EventValue event) {
        if (!(event.attached() instanceof GobValue gob) || !event.has(EventValue.Flag.HAS_XY)) {
            return event;
        }
        List<Value> gobAndPoint = ((AnyBlockValue) mapInwards(gob,
                PairValue.of(event.offsetX(), event.offsetY()))).remaining();
        PairValue inside = (PairValue) gobAndPoint.get(1);
        return event
                .withGobKeepingCarried(Lists.first(gobAndPoint))
                .withData(EventValue.packedOffset(
                                (int) Math.round(inside.x()), (int) Math.round(inside.y())),
                        EventValue.Flag.HAS_XY);
    }
}
