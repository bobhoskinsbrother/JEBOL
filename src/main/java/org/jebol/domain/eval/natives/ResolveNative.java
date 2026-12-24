package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class ResolveNative extends DefaultNative {

    private static final int WHERE_ONLY_ARRIVES = 2;

    @Override
    public String nativeName() {
        return "resolve";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("target", TypesetValue.ANY_OBJECT.members()),
                Parameter.of("source", TypesetValue.ANY_OBJECT.members()),
                Parameter.belongTo("only", "from", Set.of(BlockValue.TYPE, IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("only", "all", "extend");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Context into = arguments.get(0).fieldsAsContext().orElseThrow();
            if (into.isClosedToNewNames()) {
                throw Raised.of(EvaluationFailure.PROTECTED);
            }
            Value onlyThese = refinements.contains("only") && arguments.size() > WHERE_ONLY_ARRIVES
                    ? arguments.get(WHERE_ONLY_ARRIVES)
                    : NoneValue.none();
            resolveInto(into, arguments.get(1).fieldsAsContext().orElseThrow(),
                    refinements, onlyThese);
            return arguments.get(0);
        };
    }

    private record WordsToResolve(int startAt, Set<String> spellings, boolean limited) {

        static final WordsToResolve EVERYTHING = new WordsToResolve(1, Set.of(), false);

        boolean allows(String canonical) {
            return !limited || spellings.contains(canonical);
        }
    }

    private void resolveInto(
            Context into, Context from, Set<String> refinements, Value onlyThese) {

        List<ContextSlot> targetSlots = into.slots();
        WordsToResolve writable = chooseWordsToResolve(targetSlots, refinements, onlyThese);
        List<ContextSlot> available = from.slots();
        for (int at = writable.startAt(); at <= targetSlots.size(); at++) {
            ContextSlot slot = targetSlots.get(at - 1);
            if (slot.isProtected()) {
                continue;
            }
            boolean known = from.holds(slot.canonical());
            if (!writable.allows(slot.canonical()) || (!known && !writable.limited())) {
                continue;
            }
            if (!refinements.contains("all") && !(slot.value() instanceof UnsetValue)) {
                continue;
            }
            slot.setValue(known ? from.ownSlotFor(slot.canonical()).value() : UnsetValue.unset());
        }
        if (refinements.contains("extend")) {
            available.stream()
                    .filter(slot -> !into.hasItsOwnSlotFor(slot.canonical()) && writable.allows(slot.canonical()))
                    .forEach(slot -> into.register(slot.spelling(), slot.value()));
        }
    }

    private WordsToResolve chooseWordsToResolve(
            List<ContextSlot> targetSlots, Set<String> refinements, Value onlyThese) {

        if (!refinements.contains("only")) {
            return WordsToResolve.EVERYTHING;
        }
        if (onlyThese instanceof IntegerValue(long magnitude)) {
            int startAt = Math.max(1, (int) magnitude);
            if (startAt > targetSlots.size()) {
                return new WordsToResolve(startAt, Set.of(), true);
            }
            return new WordsToResolve(startAt,
                    targetSlots.subList(startAt - 1, targetSlots.size()).stream()
                            .map(ContextSlot::canonical)
                            .collect(Collectors.toUnmodifiableSet()),
                    true);
        }
        if (onlyThese instanceof AnyBlockValue only) {
            return new WordsToResolve(1, only.remaining().stream()
                    .filter(word -> word instanceof WordValue || word instanceof SetWordValue)
                    .map(word -> ((AnyWordValue) word).canonical())
                    .collect(Collectors.toUnmodifiableSet()),
                    true);
        }
        return WordsToResolve.EVERYTHING;
    }
}
