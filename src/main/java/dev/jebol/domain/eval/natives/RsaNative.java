package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.crypto.RsaHash;
import dev.jebol.domain.eval.crypto.RsaKey;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class RsaNative extends CipherNative {

    private static final List<String> WHAT_RSA_DOES =
            List.of("encrypt", "decrypt", "sign", "verify");

    private static final String DIGEST_WHEN_NONE_IS_NAMED = "sha256";

    private final Encodings encodings;

    public RsaNative(Encodings encodings) {
        this.encodings = encodings;
    }

    @Override
    public String nativeName() {
        return "rsa";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("rsa-key", Set.of(HandleValue.TYPE)),
                Parameter.of("data", TypesetValue.ANY_STRING.membersAnd(BinaryValue.TYPE)),
                Parameter.belongTo("verify", "signature", Set.of(BinaryValue.TYPE)),
                Parameter.belongTo("hash", "algorithm", Set.of(WordValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("encrypt", "decrypt", "sign", "verify", "hash", "oaep", "pss");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            List<String> asked = WHAT_RSA_DOES.stream().filter(refinements::contains).collect(Lists.snapshot());
            refuseAnythingButOneThing(asked, refinements);
            RsaKey key = readKeyHeldBy(arguments.get(0), RSA_HANDLE_TYPE, RsaKey.class)
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_HANDLE));
            if (asked.isEmpty()) {
                return NoneValue.none();
            }
            String action = Lists.first(asked);
            if (!key.canDecryptAndSign() && (action.equals("decrypt") || action.equals("sign"))) {
                return NoneValue.none();
            }
            return perform(action, key, arguments, refinements);
        };
    }

    private void refuseAnythingButOneThing(List<String> asked, Set<String> refinements) {
        boolean padded = isPadded(refinements);
        boolean ciphering = asked.contains("encrypt") || asked.contains("decrypt");
        if (asked.size() > 1
                || ((padded || refinements.contains("hash")) && asked.isEmpty())
                || (ciphering && refinements.contains("hash") && !padded)) {
            throw Raised.of(EvaluationFailure.BAD_REFINES);
        }
    }

    private static boolean isPadded(Set<String> refinements) {
        return refinements.contains("oaep") || refinements.contains("pss");
    }

    private Value perform(String action, RsaKey key, List<Value> arguments, Set<String> refinements) {
        byte[] data = arguments.get(1).asOctets();
        boolean padded = isPadded(refinements);
        Optional<RsaHash> hash = action.equals("encrypt") || action.equals("decrypt")
                ? hashForPadding(arguments, refinements)
                : hashForSigning(arguments, refinements);
        if (hash.isEmpty()) {
            return NoneValue.none();
        }
        RsaHash chosen = hash.get();
        Optional<byte[]> made = switch (action) {
            case "encrypt" -> padded ? key.encipherOptimally(data, chosen) : key.encipher(data);
            case "decrypt" -> padded ? key.decipherOptimally(data, chosen) : key.decipher(data);
            case "sign" -> padded ? key.signProbabilistically(data, chosen) : key.sign(data, chosen);
            default -> Optional.empty();
        };
        if (action.equals("verify")) {
            byte[] signature = readSignatureGivenTo(arguments, refinements);
            return LogicValue.of(padded
                    ? key.verifiesProbabilistically(data, signature, chosen)
                    : key.verifies(data, signature, chosen));
        }
        return made.<Value>map(BinaryValue::ofBytes).orElseGet(NoneValue::none);
    }

    private Optional<RsaHash> hashForPadding(List<Value> arguments, Set<String> refinements) {
        return RsaHash.named(digestNamedIn(arguments, refinements).orElse(DIGEST_WHEN_NONE_IS_NAMED), encodings);
    }

    private Optional<RsaHash> hashForSigning(List<Value> arguments, Set<String> refinements) {
        if (refinements.contains("hash") && digestNamedIn(arguments, refinements).isEmpty()) {
            return Optional.of(RsaHash.none());
        }
        return RsaHash.named(digestNamedIn(arguments, refinements).orElse(DIGEST_WHEN_NONE_IS_NAMED), encodings);
    }

    private Optional<String> digestNamedIn(List<Value> arguments, Set<String> refinements) {
        return refinementArgument("hash", 0, arguments, refinements)
                .filter(AnyWordValue.class::isInstance)
                .map(digest -> ((AnyWordValue) digest).canonical());
    }

    private byte[] readSignatureGivenTo(List<Value> arguments, Set<String> refinements) {
        return refinementArgument("verify", 0, arguments, refinements)
                .filter(BinaryValue.class::isInstance)
                .map(signature -> ((BinaryValue) signature).octetsFromHere())
                .orElseGet(() -> new byte[0]);
    }
}
