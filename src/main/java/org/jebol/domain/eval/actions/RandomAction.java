package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Encodings;
import org.jebol.domain.eval.RandomDrawing;
import org.jebol.domain.eval.RebolRandom;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.SecureDrawing;
import org.jebol.domain.value.ActionValue;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.HashValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class RandomAction extends DefaultNative implements ActionValue {

    private final RebolRandom randomness = new RebolRandom();
    private final RandomDrawing secureRandomness = new SecureDrawing();
    private final Encodings encodings;

    public RandomAction(Encodings encodings) {
        this.encodings = encodings;
    }

    @Override
    public String nativeName() {
        return "random";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("value");
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("seed", "secure", "only");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value given = arguments.get(0);
            if (isShuffledInPlace(given)) {
                given.requireChangeable();
            }
            if (refinements.contains("seed")) {
                return seedWith(given);
            }
            RandomDrawing drawing = refinements.contains("secure") ? secureRandomness : randomness;
            return refinements.contains("only")
                    ? given.pickAtRandom(drawing)
                    : given.randomise(drawing);
        };
    }

    private boolean isShuffledInPlace(Value given) {
        return switch (given) {
            case HashValue ignored -> false;
            case AnyBlockValue ignored -> true;
            case AnyStringValue ignored -> true;
            case BinaryValue ignored -> true;
            default -> false;
        };
    }

    private Value seedWith(Value chosen) {
        randomness.seed(chosen.asRandomSeed(encodings::computeChecksumSeed));
        return UnsetValue.unset();
    }
}
