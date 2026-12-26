package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.FileValue;

import java.util.List;
import java.util.Set;

public class ChangeDirNative extends HostNative {

    private static final String WHERE_SHELL_SAYS_IT_IS_STANDING = "PWD";

    public ChangeDirNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "change-dir";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("path", Set.of(FileValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WORKING_DIRECTORY);
            String asked = ((AnyStringValue) arguments.get(0)).text();
            return runThroughFileSystem(() -> {
                evaluator.ports().files().changeDirectory(asked);
                updateShellWorkingDirectory(evaluator);
                return FileValue.of(evaluator.ports().files().workingDirectory());
            });
        };
    }

    private void updateShellWorkingDirectory(Evaluator evaluator) {
        if (granted.allow(HostService.ENVIRONMENT)) {
            evaluator.ports().environment().assign(
                    WHERE_SHELL_SAYS_IT_IS_STANDING, evaluator.ports().files().workingDirectory());
        }
    }
}
