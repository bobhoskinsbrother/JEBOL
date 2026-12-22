package org.jebol.optional.imagenatives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

final class PremultiplyNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "premultiply";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("image", Set.of(ImageValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            ImageOperations.premultiply((ImageValue) arguments.get(0));
            return arguments.get(0);
        };
    }
}
