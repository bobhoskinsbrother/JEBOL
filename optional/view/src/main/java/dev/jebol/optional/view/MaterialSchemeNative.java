package dev.jebol.optional.view;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.natives.ColourNative;
import dev.jebol.domain.host.ColourScheme;
import dev.jebol.optional.view.material.MaterialRole;
import dev.jebol.optional.view.material.MaterialScheme;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class MaterialSchemeNative extends ColourNative {

    private static final String DARK = "dark";

    @Override
    public String nativeName() {
        return "material-scheme";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("seed", Set.of(TupleValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of(DARK);
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> schemeAsObject(MaterialScheme.tonalSpot(
                arguments.get(0) instanceof TupleValue seed ? rgbOf(seed) : MaterialScheme.BASELINE_SEED,
                ColourScheme.fromDarkness(refinements.contains(DARK))));
    }

    private int rgbOf(TupleValue seed) {
        int[] parts = readThreeParts(seed);
        return parts[0] << 16 | parts[1] << 8 | parts[2];
    }

    private static Value schemeAsObject(MaterialScheme scheme) {
        Context roles = Context.root();
        for (MaterialRole role : MaterialRole.values()) {
            int rgb = scheme.colour(role);
            roles.register(role.word(), TupleValue.of(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF));
        }
        return new ObjectValue(roles);
    }
}
