package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class ApplyNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "apply";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("func"),
                Parameter.of("block", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("only");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyBlockValue given = (AnyBlockValue) arguments.get(1);
            boolean asWritten = refinements.contains("only");
            List<Value> supplied = new ArrayList<>();
            Value callee = arguments.get(0);
            AnyBlockValue unread = given;
            while (isDo(callee) && supplied.isEmpty() && !unread.atTail()) {
                Evaluator.Step first = asWritten
                        ? new Evaluator.Step(unread.pickFirst(), unread.index() + 1, false)
                        : evaluator.evaluateNextOrRaise(unread, context);
                unread = unread.atIndex(first.nextIndex());
                if (first.value() instanceof AnyFunctionValue function) {
                    callee = function;
                    given = unread;
                } else {
                    supplied.add(first.value());
                }
            }
            supplied.addAll(asWritten ? unread.remaining() : evaluator.evaluateEachOrRaise(unread, context));
            if (callee instanceof NativeValue builtIn
                    && !builtIn.refinementsDeclaredApart().isEmpty()) {
                Value produced = applyWithRefinements(builtIn, supplied, given, evaluator);
                if (isDo(builtIn) && !supplied.isEmpty()) {
                    evaluator.callResultAsDoWould(Lists.first(supplied));
                }
                return produced;
            }
            return evaluator.applyFromBlock(callee, takeExactlyAsManyAsItTakes(callee, supplied), given);
        };
    }

    private boolean isDo(Value callee) {
        return callee instanceof NativeValue builtIn && builtIn.canReevaluateResult();
    }

    private List<Value> takeExactlyAsManyAsItTakes(Value callee, List<Value> supplied) {
        int wanted = (int) arity(callee);
        List<Value> exactly = new ArrayList<>(
                supplied.subList(0, Math.min(wanted, supplied.size())));
        while (exactly.size() < wanted) {
            exactly.add(NoneValue.none());
        }
        return exactly;
    }

    private long arity(Value callee) {
        return switch (callee) {
            case NativeValue built -> built.parameters().stream()
                    .filter(Parameter::consumesArgument)
                    .filter(parameter -> parameter.owningRefinement().isEmpty())
                    .count();
            case DefinedFunctionValue function -> function.parameters().size();
            case OperatorValue operator -> arity(operator.underlying());
            default -> 0;
        };
    }

    private Value applyWithRefinements(
            NativeValue builtIn, List<Value> supplied, AnyBlockValue given, Evaluator evaluator) {

        Set<String> asked = new LinkedHashSet<>();
        List<Value> beforeAnyRefinement = new ArrayList<>();
        Map<String, List<Value>> belongingTo = new LinkedHashMap<>();
        Optional<String> reading = Optional.empty();
        int at = 0;
        for (Value word : listWordsItTakes(builtIn, evaluator)) {
            Value next = at < supplied.size() ? supplied.get(at) : NoneValue.none();
            at++;
            if (word instanceof RefinementValue marker) {
                reading = Optional.of(marker.canonical());
                belongingTo.putIfAbsent(marker.canonical(), new ArrayList<>());
                if (next.isTruthy() || next instanceof UnsetValue) {
                    asked.add(marker.canonical());
                }
            } else if (reading.isEmpty()) {
                beforeAnyRefinement.add(next);
            } else {
                belongingTo.get(reading.get()).add(next);
            }
        }
        NativeValue refined = builtIn.askFor(asked);
        return evaluator.applyFromBlock(refined,
                listArgumentsInDeclaredOrder(refined, asked, beforeAnyRefinement, belongingTo), given);
    }

    private List<Value> listWordsItTakes(NativeValue builtIn, Evaluator evaluator) {
        Value reflect = evaluator.systemContext().readValueAt("reflect");
        return evaluator.applyFunction(reflect, List.of(builtIn, WordValue.of("words")))
                instanceof AnyBlockValue words
                ? words.remaining()
                : List.of();
    }

    private List<Value> listArgumentsInDeclaredOrder(NativeValue refined, Set<String> asked,
                                                     List<Value> beforeAnyRefinement, Map<String, List<Value>> belongingTo) {

        Deque<Value> plain = new ArrayDeque<>(beforeAnyRefinement);
        Map<String, Deque<Value>> refinementArguments = new LinkedHashMap<>();
        belongingTo.forEach((name, values) ->
                refinementArguments.put(name, new ArrayDeque<>(values)));
        List<Value> arguments = new ArrayList<>();
        for (Parameter parameter : refined.parameters()) {
            if (!parameter.consumesArgument()) {
                continue;
            }
            Optional<String> owner = parameter.owningRefinement();
            if (owner.isEmpty()) {
                arguments.add(plain.isEmpty() ? NoneValue.none() : plain.removeFirst());
            } else if (asked.contains(owner.get())) {
                Deque<Value> waiting = refinementArguments
                        .getOrDefault(owner.get(), new ArrayDeque<>());
                arguments.add(waiting.isEmpty() ? NoneValue.none() : waiting.removeFirst());
            }
        }
        return arguments;
    }
}
