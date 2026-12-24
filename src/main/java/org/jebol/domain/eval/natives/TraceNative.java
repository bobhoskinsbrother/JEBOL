package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.BootDeclarations;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.Trace;
import org.jebol.domain.eval.security.PolicyAccess;
import org.jebol.domain.eval.security.PolicyClass;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NativeValue;
import org.jebol.domain.value.OperatorValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class TraceNative extends DefaultNative {

    private final BootDeclarations declarations;

    public TraceNative(BootDeclarations declarations) {
        this.declarations = declarations;
    }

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
            tracing.writeTo(evaluator::findOutput);
            tracing.readFunctionWordsWith(this::listWords);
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

    private AnyBlockValue listWords(Value callee) {
        return switch (callee) {
            case OperatorValue operator -> listWords(operator.underlying());
            case NativeValue built -> declarations.specFor(built).declaredParameters();
            default -> (AnyBlockValue) callee.reflect(WordValue.of("words"));
        };
    }

    private int readLevelAskedFor(Value mode) {
        if (mode instanceof IntegerValue asked) {
            return Int32.read(asked);
        }
        return mode.isTruthy() ? Trace.EVERYTHING : 0;
    }
}
