package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.SecureSession;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Set;

public class TlsExchangeNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "tls-exchange";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("session", Set.of(HandleValue.TYPE)),
                Parameter.of("step", Set.of(WordValue.TYPE)),
                Parameter.of("data", Set.of(BinaryValue.TYPE, StringValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            TlsSessions.Held held = TlsSessions.unwrap(arguments.get(0));
            SecureSession session = held.session();
            Value data = arguments.get(2);
            SecureSession.Exchange exchange = switch (((AnyWordValue) arguments.get(1)).canonical()) {
                case "begin" -> session.begin();
                case "receive" -> session.receive(octetsOf(data));
                case "send" -> session.send(octetsOf(data));
                case "close" -> session.close();
                case "end" -> session.endConnection();
                default -> throw Raised.of(EvaluationFailure.INVALID_ARG, arguments.get(1));
            };
            return TlsSessions.describe(exchange, held.host());
        };
    }

    private static byte[] octetsOf(Value data) {
        return data instanceof NoneValue ? new byte[0] : data.asOctets();
    }
}
