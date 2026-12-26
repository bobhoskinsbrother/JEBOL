package dev.jebol.optional.imagenatives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.Parameter;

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
