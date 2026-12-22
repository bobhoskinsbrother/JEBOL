package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.crypto.EllipticCurveKey;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class EcdhNative extends CipherNative {

    private static final Set<String> ONLY_INIT = Set.of("init");
    private static final Set<String> ASKED_OF_A_KEY = Set.of("curve", "public", "secret");

    @Override
    public String nativeName() {
        return "ecdh";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("key", Set.of(HandleValue.TYPE, NoneValue.TYPE)),
                Parameter.belongTo("init", "type", Set.of(WordValue.TYPE)),
                Parameter.belongTo("secret", "public-key", Set.of(BinaryValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("init", "curve", "public", "secret");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            refuseMoreThanOneThingAtOnce(refinements);
            Value handle = refinements.contains("init")
                    ? makeCurveKeyOn(arguments.get(0), ((AnyWordValue) refinementArgument(
                            "init", 0, arguments, refinements).orElseThrow()).canonical(), evaluator)
                    : arguments.get(0);
            if (refinements.equals(ONLY_INIT)) {
                return handle;
            }
            Optional<EllipticCurveKey> key = readKeyHeldBy(
                    handle, ECDH_HANDLE_TYPE, EllipticCurveKey.class)
                    .filter(held -> !held.released());
            if (key.isEmpty()) {
                return NoneValue.none();
            }
            if (refinements.contains("curve")) {
                return WordValue.of(key.get().curveName());
            }
            if (refinements.contains("public")) {
                return BinaryValue.ofBytes(key.get().publishPoint());
            }
            if (refinements.contains("secret")) {
                return agreeSecretBetween(key.get(), ((BinaryValue) refinementArgument(
                        "secret", 0, arguments, refinements).orElseThrow()).octetsFromHere());
            }
            return UnsetValue.unset();
        };
    }

    private void refuseMoreThanOneThingAtOnce(Set<String> refinements) {
        if (ASKED_OF_A_KEY.stream().filter(refinements::contains).count() > 1) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
    }

    private Value makeCurveKeyOn(Value given, String curveName, Evaluator evaluator) {
        Optional<EllipticCurveKey> standing =
                readKeyHeldBy(given, ECDH_HANDLE_TYPE, EllipticCurveKey.class);
        Optional<EllipticCurveKey> free = standing.filter(EllipticCurveKey::released);
        if (free.isPresent()) {
            return free.get().startAgainOn(curveName) ? given : NoneValue.none();
        }
        return EllipticCurveKey.onCurve(curveName)
                .map(key -> wrapInHandle(ECDH_HANDLE_TYPE, key, evaluator))
                .orElseGet(NoneValue::none);
    }

    private Value agreeSecretBetween(EllipticCurveKey key, byte[] peersPoint) {
        return key.agreeWith(peersPoint)
                .<Value>map(BinaryValue::ofBytes)
                .orElseGet(NoneValue::none);
    }
}
