package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.crypto.EllipticCurveKey;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class GenerateNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "generate";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("type", Set.of(WordValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyWordValue curveNamed = (AnyWordValue) arguments.get(0);
            if (!EllipticCurveKey.curveNamesInCataloguesOrder()
                    .contains(curveNamed.canonical())) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, curveNamed);
            }
            return BinaryValue.of(0);
        };
    }
}
