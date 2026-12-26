package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.crypto.EllipticCurveKey;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class EcdsaNative extends CipherNative {

    @Override
    public String nativeName() {
        return "ecdsa";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("key", Set.of(HandleValue.TYPE, BinaryValue.TYPE)),
                Parameter.of("hash", Set.of(BinaryValue.TYPE)),
                Parameter.belongTo("verify", "signature", Set.of(BinaryValue.TYPE)),
                Parameter.belongTo("curve", "type", Set.of(WordValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("sign", "verify", "curve");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            byte[] hash = ((BinaryValue) arguments.get(1)).octetsFromHere();
            Optional<byte[]> signature = refinementArgument("verify", 0, arguments, refinements)
                    .map(given -> ((BinaryValue) given).octetsFromHere());
            Optional<AnyWordValue> curve = refinementArgument("curve", 0, arguments, refinements)
                    .map(AnyWordValue.class::cast);
            Value made = arguments.get(0) instanceof BinaryValue point
                    ? useForPoint(point.octetsFromHere(), requireKnownCurve(curve), hash, signature)
                    : useForKey(requireKey(arguments.get(0)), hash, signature);
            return refinements.contains("sign") && signature.isPresent() ? NoneValue.none() : made;
        };
    }

    private Value useForPoint(byte[] point, String curve, byte[] hash, Optional<byte[]> signature) {
        return signature.isPresent()
                ? trueOrNone(EllipticCurveKey.verifiesWithPublishedPoint(point, curve, hash, signature.get()))
                : binaryOrNone(EllipticCurveKey.signOnCurveOfPoint(point, curve, hash));
    }

    private Value useForKey(EllipticCurveKey key, byte[] hash, Optional<byte[]> signature) {
        return signature.isPresent()
                ? trueOrNone(key.verifies(hash, signature.get()))
                : binaryOrNone(key.signWithNewKey(hash));
    }

    private String requireKnownCurve(Optional<AnyWordValue> given) {
        AnyWordValue curve = given.orElseThrow(() -> Raised.of(EvaluationFailure.MISSING_ARG));
        if (!EllipticCurveKey.curveNamesInCataloguesOrder().contains(curve.canonical())) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, curve);
        }
        return curve.canonical();
    }

    private EllipticCurveKey requireKey(Value handle) {
        return readKeyHeldBy(handle, ECDH_HANDLE_TYPE, EllipticCurveKey.class)
                .filter(held -> !held.released())
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_HANDLE));
    }

    private Value trueOrNone(boolean holds) {
        return holds ? LogicValue.yes() : NoneValue.none();
    }

    private Value binaryOrNone(Optional<byte[]> octets) {
        return octets.<Value>map(BinaryValue::ofBytes).orElseGet(NoneValue::none);
    }
}
