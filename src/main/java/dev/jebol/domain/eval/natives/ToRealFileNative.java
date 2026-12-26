package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.FileValue;

import java.util.List;
import java.util.Set;

public class ToRealFileNative extends HostNative {

    public ToRealFileNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "to-real-file";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("path", Set.of(FileValue.TYPE, StringValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.FILES);
            return runThroughFileSystem(() -> evaluator.ports().files()
                    .resolvedFile(((AnyStringValue) arguments.get(0)).text()));
        };
    }
}
