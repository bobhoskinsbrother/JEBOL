package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.ContinueSignal;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.LoopSignal;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.ReturnSignal;
import org.jebol.domain.eval.ThrownSignal;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class TryNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "try";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("block", Set.of(BlockValue.TYPE, ParenValue.TYPE)),
                Parameter.belongTo("with", "handler", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("all", "with");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.setSystemState("last-error", NoneValue.none());
            Value failure;
            try {
                return evaluator.evaluateForgivingStrandedOperator(
                        (AnyBlockValue) arguments.get(0), context);
            } catch (Raised raised) {
                failure = raised.error();
            } catch (ThrownSignal | LoopSignal | ContinueSignal | ReturnSignal escaping) {
                if (!refinements.contains("all")) {
                    throw escaping;
                }
                failure = evaluator.withCallLocation(makeErrorStandingFor(escaping));
            }
            evaluator.setSystemState("last-error", failure);
            return refinements.contains("with")
                    ? handle(failure, Lists.last(arguments), evaluator, context)
                    : failure;
        };
    }

    private ErrorValue makeErrorStandingFor(RuntimeException escaping) {
        return switch (escaping) {
            case ThrownSignal thrown -> ErrorValue.of(ErrorCategory.THROW, "throw",
                    "a throw that nothing caught",
                    thrown.value(),
                    thrown.name().<Value>map(WordValue::of).orElseGet(NoneValue::none),
                    NoneValue.none());
            case LoopSignal stopped -> ErrorValue.of(ErrorCategory.THROW, "break",
                    "a break outside a loop");
            case ContinueSignal skipped -> ErrorValue.of(ErrorCategory.THROW, "continue",
                    "a continue outside a loop");
            case ReturnSignal returned -> ErrorValue.of(ErrorCategory.THROW, "return",
                    "a return outside a function",
                    returned.value() instanceof UnsetValue
                            ? NoneValue.none()
                            : returned.value());
            default -> throw escaping;
        };
    }

    private Value handle(
            Value failure, Value handler, Evaluator evaluator, Context context) {

        return handler instanceof AnyBlockValue block
                ? evaluator.evaluateOrRaise(block, context)
                : evaluator.applyToRaised(handler, failure);
    }
}
