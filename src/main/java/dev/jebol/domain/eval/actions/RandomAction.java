package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RandomDrawing;
import dev.jebol.domain.eval.RebolRandom;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.SecureDrawing;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.HashValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;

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
