package org.jebol.optional.imagenatives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.natives.ColourNative;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Parameter;

import java.util.List;

final class GrayscaleNative extends ColourNative {

    @Override
    public String nativeName() {
        return "grayscale";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("target", acceptColourOrImage()));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> recolourEveryColour(arguments.get(0),
                colour -> IntegerValue.of(measureGrey(readThreeParts(colour))),
                parts -> setAllThreeTo(measureGrey(parts)));
    }

    private int measureGrey(int[] parts) {
        return (parts[0] + parts[1] + parts[2]) / 3;
    }
}
