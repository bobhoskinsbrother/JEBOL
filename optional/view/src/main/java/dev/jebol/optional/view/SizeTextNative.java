package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.render.TextLines;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class SizeTextNative extends TextMeasuringNative {

    public SizeTextNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "size-text";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("gob", Set.of(GobValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            TextLines lines = gobText((GobValue) arguments.get(0), evaluator).lines();
            return roundToWholePixels(lines.widest(), lines.tallness());
        };
    }
}
