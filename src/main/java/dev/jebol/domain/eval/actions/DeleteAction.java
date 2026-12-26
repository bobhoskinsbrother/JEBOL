package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class DeleteAction extends PortAction {

    public DeleteAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "delete";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("path", Set.of(FileValue.TYPE, UrlValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value target = arguments.get(0);
            PortValue port = ports.makePortFor(target, evaluator, context);
            return ActionSentToPort
                    .answerOnPort(port, this, arguments, refinements, evaluator)
                    .orElseGet(() -> delete(target, port, evaluator));
        };
    }

    private Value delete(Value target, PortValue port, Evaluator evaluator) {
        if (!port.isAFile()) {
            throw ports.refuseWithNoActionFor(nativeName());
        }
        granted.require(HostService.FILES);
        ports.refuseWhenFileIsOpen(port, EvaluationFailure.NO_DELETE);
        ports.requireEntryPolicy(ports.portPath(port), evaluator);
        if (port.schemeName().equals("dir")) {
            markDirectoryClosed(port);
        }
        try {
            return evaluator.ports().files().delete(ports.portPath(port)) ? port : LogicValue.of(false);
        } catch (FilePort.Denied refused) {
            if (refused.isRefusedByHost()) {
                throw refused.raise();
            }
            throw Raised.of(EvaluationFailure.NO_DELETE, nameInRefusal(target, port));
        }
    }

    private void markDirectoryClosed(PortValue port) {
        if (port.isOpen()) {
            port.markOpen(false);
        }
    }

    private Value nameInRefusal(Value target, PortValue port) {
        return target instanceof PortValue ? ports.fileReference(port) : target;
    }
}
