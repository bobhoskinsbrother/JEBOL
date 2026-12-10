package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Binder;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class SetNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "set";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("word", TypesetValue.ANY_PATH.membersAnd(
                        WordValue.TYPE, LitWordValue.TYPE, BlockValue.TYPE, ObjectValue.TYPE)),
                Parameter.of("value", TypesetValue.ANY_TYPE.members()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("any", "only", "some");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value target = arguments.getFirst();
            Value supplied = arguments.get(1);
            if (isUnassignable(target)) {
                refuseArgument(target, "word");
            }
            target.refuseToBeWrittenWhenItReachesItsContextsOwnSelf();
            if (target instanceof ObjectValue object) {
                object.refuseWhenAnyFieldIsHidden();
            }
            if (!refinements.contains("any") && supplied instanceof UnsetValue) {
                throw Raised.of(EvaluationFailure.NEED_VALUE, target);
            }
            return switch (target) {
                case AnyWordValue word -> {
                    word.findBoundSlot().setValue(supplied);
                    yield supplied;
                }
                case AnyPathValue path ->
                        writeThroughPath(path, supplied);
                case ObjectValue into when supplied instanceof ObjectValue from
                        && !refinements.contains("only") -> {
                    refuseEachUnassignable(listWordsIn(into));
                    setFieldsFromObjectMatchedByName(into, from, refinements);
                    yield supplied;
                }
                case ObjectValue into -> spreadOver(listWordsIn(into), supplied, refinements);
                case AnyBlockValue words -> spreadOver(words.remaining(), supplied, refinements);
                default -> refuseDatatype(target);
            };
        };
    }

    private Value spreadOver(List<Value> words, Value supplied, Set<String> refinements) {
        words.forEach(Value::refuseToBeWrittenWhenItReachesItsContextsOwnSelf);
        Optional<List<Value>> values = refinements.contains("only")
                ? Optional.empty()
                : Optional.of(supplied)
                        .filter(AnyBlockValue.class::isInstance)
                        .map(block -> ((AnyBlockValue) block).remaining());
        if (!refinements.contains("any")) {
            values.ifPresent(spread -> refuseUnsetAmong(words, spread));
        }
        boolean onlySome = refinements.contains("some");
        for (int index = 0; index < words.size(); index++) {
            boolean ranOut = values.isPresent() && index >= values.get().size();
            if (ranOut && onlySome) {
                break;
            }
            Value assigned = values.isEmpty()
                    ? supplied
                    : ranOut ? NoneValue.none() : values.get().get(index);
            if (onlySome && assigned instanceof NoneValue) {
                continue;
            }
            assignTo(words.get(index), assigned);
        }
        return supplied;
    }

    private static void assignTo(Value target, Value assigned) {
        switch (target) {
            case GetWordValue named when assigned instanceof WordValue word ->
                    named.findBoundSlot().setValue(word.findBoundSlot().value());
            case AnyWordValue word when !isUnassignable(word) -> word.findBoundSlot().setValue(assigned);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, target);
        }
    }

    private void refuseUnsetAmong(List<Value> words, List<Value> values) {
        for (int index = 0; index < words.size() && index < values.size(); index++) {
            if (values.get(index) instanceof UnsetValue) {
                throw Raised.of(EvaluationFailure.NEED_VALUE, words.get(index));
            }
        }
    }

    private List<Value> listWordsIn(ObjectValue object) {
        return object.context().slots().stream()
                .<Value>map(slot -> WordValue.of(slot.spelling()).bindTo(object.context()))
                .toList();
    }

    private void refuseEachUnassignable(List<Value> words) {
        for (Value word : words) {
            if (isUnassignable(word)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, word);
            }
        }
        words.forEach(Value::refuseToBeWrittenWhenItReachesItsContextsOwnSelf);
    }

    private static boolean isUnassignable(Value word) {
        return word instanceof IssueValue || word instanceof RefinementValue;
    }

    private Value writeThroughPath(AnyBlockValue path, Value supplied) {
        List<Value> segments = path.remaining();
        if (segments.size() < 2 || !(segments.getFirst() instanceof AnyWordValue head)) {
            return refuseDatatype(path);
        }
        Value holder = head.findBoundSlot().value();
        if (holder instanceof UnsetValue) {
            throw Raised.wordHasNoValue(head);
        }
        for (int at = 1; at < segments.size() - 1; at++) {
            if (!(segments.get(at) instanceof AnyWordValue field)
                    || !(holder instanceof ObjectValue(Context fields))
                    || !fields.holds(field.canonical())) {
                return refuseDatatype(path);
            }
            holder = fields.findSlotFor(field.canonical()).value();
        }
        if (!(segments.getLast() instanceof AnyWordValue field)
                || !(holder instanceof ObjectValue(Context fields))) {
            return refuseDatatype(path);
        }
        if (!fields.holds(field.canonical())) {
            throw Raised.of(EvaluationFailure.INVALID_PATH, path, field);
        }
        fields.ownSlotFor(field.canonical()).setValue(supplied);
        return supplied;
    }

    private void setFieldsFromObjectMatchedByName(
            ObjectValue into, ObjectValue from, Set<String> refinements) {
        boolean anyValue = refinements.contains("any");
        boolean onlySome = refinements.contains("some");
        for (ContextSlot slot : listFieldsBothDeclare(into, from)) {
            Value supplied = from.context().ownSlotFor(slot.canonical()).value();
            if (!anyValue && supplied instanceof UnsetValue) {
                continue;
            }
            if (onlySome && holdsSomething(slot.value()) && !holdsSomething(supplied)) {
                continue;
            }
            slot.setValue(supplied);
        }
        for (ContextSlot slot : listFieldsBothDeclare(into, from)) {
            slot.setValue(Binder.cloneAndRebind(slot.value(),
                    Set.of(from.context()), into.context()));
        }
    }

    private List<ContextSlot> listFieldsBothDeclare(ObjectValue into, ObjectValue from) {
        return into.context().slots().stream()
                .filter(slot -> from.context().holds(slot.canonical()))
                .toList();
    }

    private boolean holdsSomething(Value held) {
        return held.datatype() != NoneValue.TYPE && held.datatype() != UnsetValue.TYPE;
    }
}
