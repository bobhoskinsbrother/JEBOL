package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.crypto.DiffieHellmanKey;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class DhNative extends CipherNative {

    @Override
    public String nativeName() {
        return "dh";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("dh-key", Set.of(HandleValue.TYPE)),
                Parameter.belongTo("secret", "public-key", Set.of(BinaryValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("public", "secret");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (refinements.contains("public") && refinements.contains("secret")) {
                throw Raised.of(EvaluationFailure.BAD_REFINES);
            }
            Optional<DiffieHellmanKey> key = readKeyHeldBy(
                    arguments.get(0), DHM_HANDLE_TYPE, DiffieHellmanKey.class)
                    .filter(held -> !held.released());
            if (key.isEmpty()) {
                return NoneValue.none();
            }
            if (refinements.contains("public")) {
                return BinaryValue.ofBytes(key.get().paddedPublicValue());
            }
            if (refinements.contains("secret")) {
                return agreeSecretBetween(key.get(),
                        ((BinaryValue) arguments.get(1)).octetsFromHere());
            }
            return NoneValue.none();
        };
    }

    private Value agreeSecretBetween(DiffieHellmanKey key, byte[] peersValue) {
        return key.agreeWith(peersValue)
                .<Value>map(BinaryValue::ofBytes)
                .orElseGet(NoneValue::none);
    }
}
