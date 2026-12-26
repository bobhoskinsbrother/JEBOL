package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public class ReduceNative extends BlockBuildingNative {

    @Override
    public String nativeName() {
        return "reduce";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("block"),
                Parameter.belongTo("into", "target", TypesetValue.ANY_BLOCK.members()),
                Parameter.belongTo("only", "words", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("into", "only", "no-set");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value source = arguments.get(0);
            Optional<Value> target = refinementArgument("into", 0, arguments, refinements);
            Optional<AnyBlockValue> reduced = reduceFrom(source, evaluator, context,
                    refinementArgument("only", 0, arguments, refinements), refinements);
            if (reduced.isEmpty() && target.isEmpty()) {
                return source;
            }
            AnyBlockValue results = reduced.orElseGet(() ->
                    BlockValue.of(List.of(readWordOrPath(source, evaluator, context))));
            if (target.isEmpty() || !(target.get() instanceof AnyBlockValue into)) {
                return source instanceof ParenValue
                        ? ParenValue.of(results.remaining())
                        : results.asBlock();
            }
            return splice(results, into);
        };
    }

    private Optional<AnyBlockValue> reduceFrom(Value source, Evaluator evaluator, Context context,
                                               Optional<Value> exceptions, Set<String> refinements) {
        if (!(source instanceof AnyBlockValue toReduce)
                || !(toReduce instanceof BlockValue || toReduce instanceof ParenValue)) {
            return Optional.empty();
        }
        if (refinements.contains("no-set")) {
            return Optional.of(BlockValue.of(evaluator.reduceLeavingSetWords(toReduce)));
        }
        if (refinements.contains("only")) {
            return Optional.of(BlockValue.of(
                    reduceOnlyWordsAndPaths(toReduce, exceptions, evaluator, context)));
        }
        return Optional.of(evaluator.evaluateEachKeepingLineShape(
                toReduce, evaluator.systemContext()));
    }

    private List<Value> reduceOnlyWordsAndPaths(
            AnyBlockValue block, Optional<Value> exceptions, Evaluator evaluator, Context context) {
        Set<String> kept = exceptions
                .filter(AnyBlockValue.class::isInstance)
                .map(excepted -> ((AnyBlockValue) excepted).remaining().stream()
                        .filter(AnyWordValue.class::isInstance)
                        .map(word -> ((AnyWordValue) word).canonical())
                        .collect(Collectors.toSet()))
                .orElse(Set.of());
        List<Value> results = new ArrayList<>();
        for (Value item : block.remaining()) {
            results.add(switch (item) {
                case WordValue word when !kept.contains(word.canonical()) -> readSetWord(word);
                case PathValue path when !startsWithAny(kept, path) -> evaluator.pathValueIn(path, context);
                default -> item;
            });
        }
        return results;
    }

    private static Value readSetWord(WordValue word) {
        Value held = word.findBoundSlot().value();
        if (held instanceof UnsetValue) {
            throw Raised.wordHasNoValue(word);
        }
        return held;
    }

    private static boolean startsWithAny(Set<String> kept, PathValue path) {
        return !path.atTail() && path.pickFirst() instanceof WordValue first && kept.contains(first.canonical());
    }
}
