package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.ConsoleMode;
import dev.jebol.domain.host.ConsolePort;
import dev.jebol.domain.value.WordValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.AnyWordValue;

import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ModifyAction extends PortAction {

    private static final Set<String> MODES_FILE_TAKES = Set.of(
            "owner-read", "owner-write", "owner-execute",
            "group-read", "group-write", "group-execute",
            "world-read", "world-write", "world-execute");

    public ModifyAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "modify";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("target", Set.of(PortValue.TYPE, FileValue.TYPE)),
                Parameter.of("field", Set.of(WordValue.TYPE, NoneValue.TYPE)),
                Parameter.of("value"));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                modify(arguments.get(0), arguments.get(1), arguments.get(2), evaluator.ports().console());
    }

    private Value modify(Value target, Value field, Value given, ConsolePort console) {
        if (target instanceof PortValue port && port.schemeName().equals("crypt")) {
            ports.cryptPort().refuseWhenClosed(port);
            return field instanceof AnyWordValue setting
                    ? ports.cryptPort().modify(port, setting.canonical(), given)
                    : port;
        }
        if (target instanceof FileValue || target instanceof PortValue port && port.isAFile()) {
            return modifyFile(target, field);
        }
        return switchConsoleMode(field, given, console);
    }

    private Value modifyFile(Value target, Value field) {
        if (field instanceof AnyWordValue mode && !MODES_FILE_TAKES.contains(mode.canonical())) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, field);
        }
        return target instanceof PortValue ? LogicValue.of(true) : NoneValue.none();
    }

    private Value switchConsoleMode(Value field, Value given, ConsolePort console) {
        if (!(field instanceof AnyWordValue mode) || !ports.consoleModes().contains(mode.canonical())) {
            throw Raised.of(EvaluationFailure.BAD_FILE_MODE, field);
        }
        if (!(given instanceof LogicValue setting)) {
            throw Raised.of(EvaluationFailure.INVALID_VALUE_FOR, given, mode);
        }
        console.switchMode(ConsoleMode.valueOf(mode.canonical().toUpperCase(Locale.ROOT)), setting.truth());
        return given;
    }
}
