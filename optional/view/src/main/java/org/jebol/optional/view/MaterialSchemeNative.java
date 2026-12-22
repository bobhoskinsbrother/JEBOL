package org.jebol.optional.view;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.natives.ColourNative;
import org.jebol.optional.view.material.MaterialRole;
import org.jebol.optional.view.material.MaterialScheme;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.TupleValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class MaterialSchemeNative extends ColourNative {

    @Override
    public String nativeName() {
        return "material-scheme";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("seed", Set.of(TupleValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> schemeAsObject(MaterialScheme.tonalSpotLight(
                arguments.get(0) instanceof TupleValue seed ? rgbOf(seed) : MaterialScheme.BASELINE_SEED));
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
