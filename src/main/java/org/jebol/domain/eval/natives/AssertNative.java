package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class AssertNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "assert";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("conditions", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("type");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyBlockValue conditions = (AnyBlockValue) arguments.get(0);
            return refinements.contains("type")
                    ? assertEveryType(conditions, evaluator, context)
                    : assertEveryCondition(conditions, evaluator, context);
        };
    }

    private Value assertEveryType(AnyBlockValue pairs, Evaluator evaluator, Context context) {
        List<Value> items = pairs.remaining();
        for (int at = 0; at < items.size(); at += 2) {
            Value subject = items.get(at);
            Value held = readValueNamedBy(subject, evaluator, context);
            if (at + 1 >= items.size()) {
                throw Raised.of(EvaluationFailure.MISSING_ARG);
            }
            Value type = items.get(at + 1);
            boolean namesTypes = type instanceof BlockValue || type instanceof WordValue
                    || type instanceof TypesetValue || type instanceof Datatype;
            if (!namesTypes) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, type);
            }
            if (!isOfType(held, type)) {
                throw Raised.of(EvaluationFailure.WRONG_TYPE, subject);
            }
        }
        return LogicValue.of(true);
    }

    private Value readValueNamedBy(Value subject, Evaluator evaluator, Context context) {
        return switch (subject) {
            case WordValue word -> word.findBoundSlot().value();
            case PathValue ignored -> evaluator.evaluateOrRaise(BlockValue.of(List.of(subject)), context);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, subject);
        };
    }

    private Value assertEveryCondition(
            AnyBlockValue conditions, Evaluator evaluator, Context context) {

        AnyBlockValue at = conditions;
        while (!at.atTail()) {
            Evaluator.Step step = evaluator.evaluateNextOrRaise(at, context);
            at = at.atIndex(step.nextIndex());
            if (step.metEndMarker() || !step.value().isTruthy()) {
                throw Raised.of(EvaluationFailure.ASSERT_FAILED,
                        BlockValue.of(conditions.remaining()));
            }
        }
        return LogicValue.of(true);
    }

    private static boolean isOfType(Value held, Value type) {
        return switch (readValueIfWord(type)) {
            case Datatype wanted -> held.datatype() == wanted;
            case TypesetValue set -> set.holds(held.datatype());
            case BlockValue several -> isOfAnyType(held, several.remaining());
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, type);
        };
    }

    private static boolean isOfAnyType(Value held, List<Value> types) {
        for (Value type : types) {
            Value named = readValueIfWord(type);
            boolean matches = switch (named) {
                case Datatype wanted -> held.datatype() == wanted;
                case TypesetValue set -> set.holds(held.datatype());
                default -> throw Raised.of(EvaluationFailure.INVALID_TYPE, named.datatype());
            };
            if (matches) {
                return true;
            }
        }
        return false;
    }

    private static Value readValueIfWord(Value type) {
        return type instanceof WordValue word ? word.findBoundSlot().value() : type;
    }
}
