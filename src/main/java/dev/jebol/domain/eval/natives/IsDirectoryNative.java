package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class IsDirectoryNative extends HostNative {

    public IsDirectoryNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "dir?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("target", Set.of(FileValue.TYPE, UrlValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("check");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value target = arguments.get(0);
            if (!(target instanceof AnyStringValue address) || address.text().isEmpty()) {
                return LogicValue.of(false);
            }
            if (refinements.contains("check")
                    && target instanceof FileValue
                    && liesOnDiskAsDirectory(evaluator, address.text())) {
                return LogicValue.of(true);
            }
            return LogicValue.of(endsWayDirectoryIsWritten(address.text()));
        };
    }

    private boolean endsWayDirectoryIsWritten(String path) {
        char last = path.charAt(path.length() - 1);
        return last == '/' || last == '\\';
    }

    private boolean liesOnDiskAsDirectory(Evaluator evaluator, String path) {
        granted.require(HostService.FILES);
        return runThroughFileSystem(() -> LogicValue.of(evaluator.ports().files().isDirectory(path))).isTruthy();
    }
}
