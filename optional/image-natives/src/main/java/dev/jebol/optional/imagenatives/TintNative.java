package dev.jebol.optional.imagenatives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.natives.ColourNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.TypesetValue;

import java.util.List;
import java.util.Set;

final class TintNative extends ColourNative {

    @Override
    public String nativeName() {
        return "tint";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("target", acceptColourOrImage()),
                Parameter.of("rgb", Set.of(TupleValue.TYPE)),
                Parameter.of("amount", TypesetValue.NUMBER.members()));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            int[] mixture = readThreeParts((TupleValue) arguments.get(1));
            double amount = Comparison.asDouble(arguments.get(2));
            return recolourEveryColour(arguments.get(0),
                    colour -> recolourTuple(colour, parts -> tint(parts, mixture, amount)),
                    parts -> tint(parts, mixture, amount));
        };
    }

    private int[] tint(int[] target, int[] mixture, double amount) {
        double towards = Math.clamp(amount, 0.0, 1.0);
        double away = 1.0 - towards;
        int[] mixed = new int[3];
        for (int part = 0; part < 3; part++) {
            double from = target[part];
            double to = mixture[part];
            double moved = from >= to
                    ? to + ((from - to) * away)
                    : from + ((to - from) * towards);
            mixed[part] = Math.clamp((int) (0.5 + moved), 0, 255);
        }
        return mixed;
    }
}
