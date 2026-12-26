package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.BindingWalk;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

public class BindNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "bind";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("word"), Parameter.of("target"));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("copy", "only", "new", "set");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value targetGiven = arguments.get(1);
            Context target = findContextFor(targetGiven).orElseThrow(() ->
                    Raised.of(EvaluationFailure.INVALID_ARG, targetGiven));
            return switch (arguments.get(0)) {
                case AnyWordValue word -> bindWordInto(word, target, refinements.contains("new"));
                case AnyBlockValue block -> bindBlockInto(block, target, refinements);
                default -> refuseArgument(arguments.get(0), "word");
            };
        };
    }

    private Optional<Context> findContextFor(Value target) {
        if (target instanceof AnyWordValue word) {
            if (!word.isBound()) {
                throw Raised.wordNotBound(word);
            }
            return Optional.of(word.binding());
        }
        return target.fieldsAsContext();
    }

    private Value bindWordInto(AnyWordValue word, Context target, boolean addsWhatIsMissing) {
        if (addsWhatIsMissing) {
            target.register(word.spelling());
        }
        if (target.declaresItRelatively(word.canonical())) {
            return word.bindTo(target);
        }
        if (!target.holdsWhereResolved(word.canonical())) {
            throw Raised.of(EvaluationFailure.NOT_IN_CONTEXT, word);
        }
        return word.bindTo(target.contextHolding(word.canonical()));
    }

    private Value bindBlockInto(AnyBlockValue block, Context target, Set<String> refinements) {

        boolean deeply = !refinements.contains("only");
        boolean copies = refinements.contains("copy");
        AnyBlockValue bound = copies ? block.copyAsCode() : block;
        BindingWalk.addingWords(target, findWordsToAdd(refinements), deeply)
                .bind(copies ? bound : bound.atIndex(1));
        return bound;
    }

    private static Predicate<AnyWordValue> findWordsToAdd(Set<String> refinements) {
        if (refinements.contains("new")) {
            return word -> true;
        }
        return refinements.contains("set") ? SetWordValue.class::isInstance : word -> false;
    }
}
