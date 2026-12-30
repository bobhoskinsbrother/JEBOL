package dev.jebol.optional.view;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Set;

public final class CaptureFunctionKeysNative extends ScreenNative {

    public CaptureFunctionKeysNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "capture-function-keys";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("keys", Set.of(BlockValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            BlockValue named = (BlockValue) arguments.get(0);
            List<String> keys = named.remaining().stream().map(this::readKey).collect(Lists.snapshot());
            runThroughScreen(() -> evaluator.ports().screen().captureFunctionKeys(keys));
            return UnsetValue.unset();
        };
    }

    private String readKey(Value key) {
        if (key instanceof WordValue word && word.canonical().matches("f([1-9]|1[0-2])")) {
            return word.canonical();
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, key);
    }
}
