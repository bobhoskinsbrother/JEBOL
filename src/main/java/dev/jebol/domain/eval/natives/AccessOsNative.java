package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.ProcessPort;
import dev.jebol.domain.host.ProcessPort.WhoProcessRunsAs;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class AccessOsNative extends DefaultNative {

    private static final String PROCESS_NUMBER = "pid";

    private static final Map<String, WhoProcessRunsAs> IDENTITY_FIELDS = Map.of(
            "uid", WhoProcessRunsAs.REAL_USER,
            "euid", WhoProcessRunsAs.EFFECTIVE_USER,
            "gid", WhoProcessRunsAs.REAL_GROUP,
            "egid", WhoProcessRunsAs.EFFECTIVE_GROUP);

    private static final int TERMINATE = 15;

    private static final int HIGHEST_SIGNAL = 64;

    private static final int PROCESS_AND_SIGNAL = 2;

    private final GrantedServices grantedServices;

    public AccessOsNative(GrantedServices grantedServices) {
        this.grantedServices = grantedServices;
    }

    @Override
    public String nativeName() {
        return "access-os";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("field", Set.of(WordValue.TYPE)),
                Parameter.belongTo("set", "value", Set.of(IntegerValue.TYPE, BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("set");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyWordValue field = (AnyWordValue) arguments.get(0);
            Optional<Value> setTo = refinementArgument("set", 0, arguments, refinements);
            if (PROCESS_NUMBER.equals(field.canonical())) {
                return setTo.map(asked -> {
                    evaluator.policies().require(PolicyClass.CALL, PolicyAccess.EXECUTE, Optional.of(asked));
                    return signal(field, asked, evaluator.ports().processes());
                }).orElseGet(() -> IntegerValue.of(evaluator.ports().machine().processNumber()));
            }
            WhoProcessRunsAs asked = Optional.ofNullable(IDENTITY_FIELDS.get(field.canonical()))
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, field));
            return setTo.isPresent()
                    ? refuseToChangeWhoProcessRunsAs(field, setTo.get())
                    : askWhoProcessRunsAs(field, asked, evaluator);
        };
    }

    private Value askWhoProcessRunsAs(AnyWordValue field, WhoProcessRunsAs asked,
                                      Evaluator evaluator) {
        long answered = evaluator.ports().processes().identify(asked)
                .orElseThrow(() -> Raised.of(EvaluationFailure.NOT_HERE, field));
        return IntegerValue.of(answered);
    }

    private Value refuseToChangeWhoProcessRunsAs(AnyWordValue field, Value given) {
        if (!(given instanceof IntegerValue)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        }
        throw Raised.of(EvaluationFailure.NOT_HERE, field);
    }

    private Value signal(AnyWordValue field, Value asked, ProcessPort processes) {
        if (asked instanceof IntegerValue(long process)) {
            return end(field, process, TERMINATE, processes);
        }
        List<Value> pair = ((AnyBlockValue) asked).remaining();
        if (pair.size() != PROCESS_AND_SIGNAL) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        }
        long process = readWholeNumberOrRefuse(pair.get(0));
        int signal = (int) readWholeNumberOrRefuse(pair.get(1));
        return end(field, process, signal, processes);
    }

    private long readWholeNumberOrRefuse(Value given) {
        if (given instanceof IntegerValue(long magnitude)) {
            return magnitude;
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, given);
    }

    private Value end(AnyWordValue field, long process, int signal, ProcessPort processes) {
        grantedServices.require(HostService.PROCESSES);
        try {
            if (!processes.isRunning(process)) {
                throw Raised.of(EvaluationFailure.PROCESS_NOT_FOUND, IntegerValue.of(process));
            }
            if (!processes.hasSignal(signal)) {
                throw Raised.of(EvaluationFailure.NOT_HERE, field);
            }
            if (signal < 0 || signal > HIGHEST_SIGNAL) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, IntegerValue.of(signal));
            }
            if (!processes.end(process, signal)) {
                throw Raised.of(EvaluationFailure.PERMISSION_DENIED);
            }
            return LogicValue.yes();
        } catch (FilePort.Denied refused) {
            throw refused.raise();
        }
    }
}
