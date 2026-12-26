package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.host.SecureSession;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.JavaObjectValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Locale;

final class TlsSessions {

    static final String HANDLE_TYPE = "tls-session";

    record Held(SecureSession session, String host) {
    }

    private TlsSessions() {
    }

    static Value wrap(SecureSession session, String host, Evaluator evaluator) {
        return HandleValue.wrapContext(HANDLE_TYPE, evaluator.nextCipherIdentity(),
                JavaObjectValue.of(new Held(session, host)));
    }

    static Held unwrap(Value given) {
        if (given instanceof HandleValue handle
                && HANDLE_TYPE.equals(handle.typeName())
                && handle.payload() instanceof JavaObjectValue carried
                && carried.held().orElse(null) instanceof Held held) {
            return held;
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, given);
    }

    static Value describe(SecureSession.Exchange exchange, String host) {
        Value reason = exchange.failure().<Value>map(failure -> switch (failure) {
            case SecureSession.Failure.Mistrusted(var mistrust) -> StringValue.of(mistrust.explainTo(host));
            case SecureSession.Failure.Refused(String why) -> StringValue.of(why);
        }).orElseGet(NoneValue::none);
        return BlockValue.of(List.of(
                BinaryValue.ofBytes(exchange.toNetwork()),
                BinaryValue.ofBytes(exchange.arrived()),
                WordValue.of(exchange.state().name().toLowerCase(Locale.ROOT)),
                reason));
    }
}
