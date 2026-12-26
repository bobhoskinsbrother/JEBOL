package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class CreateAction extends PortAction {

    public CreateAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "create";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("path", Set.of(FileValue.TYPE, UrlValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            PortValue port = ports.makePortFor(arguments.get(0), evaluator, context);
            return ActionSentToPort
                    .answerOnPort(port, this, arguments, refinements, evaluator)
                    .orElseGet(() -> create(port, evaluator));
        };
    }

    private Value create(PortValue port, Evaluator evaluator) {
        if (!port.isAFile()) {
            throw ports.refuseWithNoActionFor(nativeName());
        }
        granted.require(HostService.FILES);
        String path = ports.portPath(port);
        if (path.endsWith("/")) {
            ports.createDirectory(port, evaluator);
            return port;
        }
        if (port.isOpen()) {
            return port;
        }
        ports.requireFilePolicy(path, evaluator, Set.of(PolicyAccess.WRITE));
        return ports.runThroughFileSystem(() -> {
            evaluator.ports().files().write(path, new byte[0]);
            return port;
        });
    }
}
