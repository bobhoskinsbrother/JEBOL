package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class RenameAction extends PortAction {

    public RenameAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "rename";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        Set<Datatype> end = Set.of(FileValue.TYPE, BlockValue.TYPE, PortValue.TYPE, UrlValue.TYPE);
        return List.of(Parameter.of("from", end), Parameter.of("to", end));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value asked = arguments.get(0);
            PortValue from = ports.makePortFor(asked, evaluator, context);
            return ActionSentToPort
                    .answerOnPort(from, this, arguments, refinements, evaluator)
                    .orElseGet(() -> rename(asked, from, arguments.get(1), evaluator));
        };
    }

    private Value rename(Value asked, PortValue from, Value destination, Evaluator evaluator) {
        if (!from.isAFile()) {
            throw ports.refuseWithNoActionFor(nativeName());
        }
        if (!(destination instanceof FileValue to)) {
            throw Raised.of(EvaluationFailure.NO_RENAME, nameInRefusal(asked, from));
        }
        granted.require(HostService.FILES);
        ports.refuseWhenFileIsOpen(from, EvaluationFailure.NO_RENAME);
        ports.requireEntryPolicy(ports.portPath(from), evaluator);
        ports.requireEntryPolicy(to.text(), evaluator);
        try {
            evaluator.ports().files().rename(ports.portPath(from), to.text());
        } catch (FilePort.Denied refused) {
            if (refused.isRefusedByHost()) {
                throw refused.raise();
            }
            throw Raised.of(EvaluationFailure.NO_RENAME, nameInRefusal(asked, from));
        }
        return from;
    }

    private Value nameInRefusal(Value asked, PortValue from) {
        return asked instanceof PortValue ? ports.fileReference(from) : asked;
    }
}
