package dev.jebol.optional.imagenatives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.natives.ColourNative;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

final class LuminosityNative extends ColourNative {

    @Override
    public String nativeName() {
        return "luminosity";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("target", acceptColourOrImage()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("luma");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            boolean luma = refinements.contains("luma");
            return recolourEveryColour(arguments.get(0),
                    colour -> IntegerValue.of(measureLuminosityTruncated(readThreeParts(colour), luma)),
                    parts -> setAllThreeTo(measureLuminosityTruncated(parts, luma)));
        };
    }

    private int measureLuminosityTruncated(int[] parts, boolean luma) {
        return luma
                ? (int) ((0.299 * parts[0]) + (0.587 * parts[1]) + (0.114 * parts[2]))
                : (int) ((0.2126 * parts[0]) + (0.7152 * parts[1]) + (0.0722 * parts[2]));
    }
}
