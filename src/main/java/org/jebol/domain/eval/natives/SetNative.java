package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Binder;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class SetNative extends DefaultNative {

    private static final int SHORTEST_PATH = 2;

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
            Value target = arguments.get(0);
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
                case AnyPathValue path when path.lengthFromHere() < SHORTEST_PATH -> refuseDatatype(path);
                case AnyPathValue path -> {
                    evaluator.writeThroughPath(path, supplied, context);
                    yield supplied;
                }
                case ObjectValue into when supplied instanceof ObjectValue from
                        && !refinements.contains("only") -> {
                    into.context().slots().forEach(ContextSlot::requireAssignable);
                    setFieldsFromObjectMatchedByName(into, from, refinements);
                    yield supplied;
                }
                case ObjectValue into -> {
                    spreadOverFields(into.context().slots(), supplied, refinements);
                    yield supplied;
                }
                case AnyBlockValue words -> spreadOver(words.remaining(), supplied, refinements);
                default -> refuseDatatype(target);
            };
        };
    }

    private Optional<List<Value>> readValuesToSpread(Value supplied, Set<String> refinements) {
        return Optional.of(supplied)
                .filter(value -> value instanceof AnyBlockValue && !refinements.contains("only"))
                .map(block -> ((AnyBlockValue) block).remaining());
    }

    private static Value valueFor(int index, Optional<List<Value>> spread, Value supplied) {
        return spread.isEmpty()
                ? supplied
                : index < spread.get().size() ? spread.get().get(index) : NoneValue.none();
    }

    private void spreadOverFields(List<ContextSlot> fields, Value supplied, Set<String> refinements) {
        Optional<List<Value>> spread = readValuesToSpread(supplied, refinements);
        for (int index = 0; index < fields.size(); index++) {
            fields.get(index).requireAssignable();
            if (!refinements.contains("any") && valueFor(index, spread, supplied) instanceof UnsetValue) {
                throw Raised.of(EvaluationFailure.NEED_VALUE, SetWordValue.of(fields.get(index).spelling()));
            }
        }
        boolean stopsWithTheValues = refinements.contains("some")
                && spread.filter(values -> !values.isEmpty()).isPresent();
        int reached = stopsWithTheValues ? Math.min(fields.size(), spread.get().size()) : fields.size();
        for (int index = 0; index < reached; index++) {
            fields.get(index).setValue(valueFor(index, spread, supplied));
        }
    }

    private Value spreadOver(List<Value> words, Value supplied, Set<String> refinements) {
        words.forEach(Value::refuseToBeWrittenWhenItReachesItsContextsOwnSelf);
        Optional<List<Value>> spread = readValuesToSpread(supplied, refinements);
        if (!refinements.contains("any")) {
            spread.ifPresent(values -> refuseUnsetAmong(words, values));
        }
        for (int index = 0; index < words.size(); index++) {
            Value assigned = valueFor(index, spread, supplied);
            if (refinements.contains("some") && assigned instanceof NoneValue
                    && !(words.get(index) instanceof UnsetValue)) {
                continue;
            }
            assignTo(words.get(index), assigned);
        }
        return supplied;
    }

    private static void assignTo(Value target, Value assigned) {
        switch (target) {
            case AnyWordValue word when !isUnassignable(word) ->
                    word.findBoundSlot().setValue(valueReadFor(word, assigned));
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, target);
        }
    }

    private void refuseUnsetAmong(List<Value> words, List<Value> values) {
        for (int index = 0; index < words.size() && index < values.size(); index++) {
            Value word = words.get(index);
            if (word instanceof AnyWordValue named && !isUnassignable(named)
                    && valueReadFor(named, values.get(index)) instanceof UnsetValue) {
                throw Raised.of(EvaluationFailure.NEED_VALUE, word);
            }
        }
    }

    private static Value valueReadFor(AnyWordValue target, Value given) {
        return target instanceof GetWordValue && given instanceof WordValue word
                ? word.findBoundSlot().value()
                : given;
    }

    private static boolean isUnassignable(Value word) {
        return word instanceof IssueValue || word instanceof RefinementValue;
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
                .filter(slot -> from.context().holds(slot.canonical())).collect(Lists.snapshot());
    }

    private boolean holdsSomething(Value held) {
        return held.datatype() != NoneValue.TYPE && held.datatype() != UnsetValue.TYPE;
    }
}
