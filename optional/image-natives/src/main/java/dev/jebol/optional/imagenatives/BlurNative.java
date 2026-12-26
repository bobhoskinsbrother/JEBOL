package dev.jebol.optional.imagenatives;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

final class BlurNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "blur";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("image", Set.of(ImageValue.TYPE)),
                Parameter.of("radius", TypesetValue.NUMBER.members()));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            ImageOperations.blur((ImageValue) arguments.get(0),
                    (int) Math.round(Arithmetic.asMagnitude(arguments.get(1))));
            return arguments.get(0);
        };
    }
}
