package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class RequestDirNative extends WindowNative {

    public RequestDirNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "request-dir";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.belongTo("title", "text", Set.of(StringValue.TYPE)),
                Parameter.belongTo("dir", "name", Set.of(FileValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("title", "dir", "keep");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WINDOWS);
            return waitForOperator(evaluator, () -> evaluator.ports().windows().chooseDirectory(
                            textGivenFor("dir", arguments, refinements),
                            textGivenFor("title", arguments, refinements))
                    .<Value>map(FileValue::of)
                    .orElseGet(NoneValue::none));
        };
    }
}
