package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.crypto.DiffieHellmanKey;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class DhInitNative extends CipherNative {

    @Override
    public String nativeName() {
        return "dh-init";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("g", Set.of(BinaryValue.TYPE)),
                Parameter.of("p", Set.of(BinaryValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> DiffieHellmanKey.generateFor(
                        ((BinaryValue) arguments.get(0)).octetsFromHere(),
                        ((BinaryValue) arguments.get(1)).octetsFromHere())
                .map(key -> wrapInHandle(DHM_HANDLE_TYPE, key, evaluator))
                .orElseGet(NoneValue::none);
    }
}
