package dev.jebol.domain.eval.natives;

import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

public class EchoNative extends HostNative {

    private static final String WHERE_TRUE_ECHO_WRITES = "output.txt";

    public EchoNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "echo";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("target",
                Set.of(FileValue.TYPE, NoneValue.TYPE, LogicValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.stopEchoing();
            Value target = arguments.get(0);
            if (target instanceof NoneValue || !target.isTruthy()) {
                return UnsetValue.unset();
            }
            granted.require(HostService.FILES);
            String path = target instanceof AnyStringValue address
                    ? address.text()
                    : WHERE_TRUE_ECHO_WRITES;
            evaluator.policies().requireFile(path, PolicyAccess.WRITE);
            FilePort files = evaluator.ports().files();
            return runThroughFileSystem(() -> {
                files.write(path, new byte[0]);
                evaluator.alsoWriteTo(text -> files.appendTo(
                        path, text.getBytes(StandardCharsets.UTF_8)));
                return UnsetValue.unset();
            });
        };
    }
}
