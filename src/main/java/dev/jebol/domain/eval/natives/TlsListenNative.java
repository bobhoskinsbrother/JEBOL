package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class TlsListenNative extends TlsServerNative {

    @Override
    public String nativeName() {
        return "tls-listen";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("certificates", Set.of(BlockValue.TYPE)),
                Parameter.of("key", Set.of(HandleValue.TYPE)),
                Parameter.of("port", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            int port = (int) ((IntegerValue) arguments.get(2)).magnitude();
            evaluator.ports().secureTransport()
                    .prepareServer(port, readChain(arguments.get(0)), readServingKey(arguments.get(1)));
            return NoneValue.none();
        };
    }
}
