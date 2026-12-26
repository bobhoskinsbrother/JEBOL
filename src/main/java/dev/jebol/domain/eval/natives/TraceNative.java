package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.Trace;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Int32;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class TraceNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "trace";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("mode", Set.of(IntegerValue.TYPE, LogicValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("back", "function");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.policies().require(PolicyClass.DEBUG, PolicyAccess.READ, Optional.empty());
            Value mode = arguments.get(0);
            Trace tracing = evaluator.tracing();
            if (refinements.contains("back") && mode instanceof IntegerValue lines) {
                tracing.showLastAndStopTracing(Int32.read(lines));
                return UnsetValue.unset();
            }
            tracing.keepRatherThanPrint(refinements.contains("back") && mode.isTruthy());
            tracing.setLevel(readLevelAskedFor(mode), refinements.contains("function"),
                    evaluator.countCallsOpen() - 1);
            return UnsetValue.unset();
        };
    }

    private int readLevelAskedFor(Value mode) {
        if (mode instanceof IntegerValue asked) {
            return Int32.read(asked);
        }
        return mode.isTruthy() ? Trace.EVERYTHING : 0;
    }
}
