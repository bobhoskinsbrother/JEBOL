package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.render.GobText;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class OffsetToCaretNative extends TextMeasuringNative {

    public OffsetToCaretNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "offset-to-caret";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("gob", Set.of(GobValue.TYPE)),
                Parameter.of("position", Set.of(PairValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            GobText text = gobText((GobValue) arguments.get(0), evaluator);
            PairValue point = (PairValue) arguments.get(1);
            return text.findBlockAtCaret(
                            text.lines().findCaretNearest(point.x(), point.y(), text.layout(), text.findGobsOwnBox()))
                    .<Value>map(found -> found)
                    .orElseGet(NoneValue::none);
        };
    }
}
