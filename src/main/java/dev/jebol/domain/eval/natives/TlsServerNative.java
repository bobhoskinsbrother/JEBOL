package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.crypto.RsaKey;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.domain.host.RsaServerKey;
import dev.jebol.domain.host.SecureSession;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class TlsServerNative extends CipherNative {

    @Override
    public String nativeName() {
        return "tls-server";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("certificates", Set.of(BlockValue.TYPE)),
                Parameter.of("key", Set.of(HandleValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            List<byte[]> chain = readChain(arguments.get(0));
            RsaServerKey key = readServingKey(arguments.get(1));
            try {
                SecureSession session = evaluator.ports().secureTransport().startServer(chain, key);
                return TlsSessions.wrap(session, "a client", evaluator);
            } catch (NetworkPort.Refused refused) {
                throw new Raised(ErrorValue.of(ErrorCategory.ACCESS, refused.errorId(), refused.getMessage(),
                        StringValue.of(refused.subject())));
            }
        };
    }

    protected static List<byte[]> readChain(Value certificates) {
        return ((AnyBlockValue) certificates).remaining().stream()
                .map(TlsServerNative::readCertificate).collect(Lists.snapshot());
    }

    protected RsaServerKey readServingKey(Value key) {
        return readKeyHeldBy(key, RSA_HANDLE_TYPE, RsaKey.class)
                .flatMap(RsaKey::servingParts)
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, key));
    }

    private static byte[] readCertificate(Value certificate) {
        if (!(certificate instanceof BinaryValue binary)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, certificate);
        }
        return binary.readBytesFromHere();
    }
}
