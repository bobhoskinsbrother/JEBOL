package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.List;

public final class ObjectActions implements Actions {

    private final ObjectValue object;

    public ObjectActions(ObjectValue object) {
        this.object = object;
    }

    @Override
    public Value subject() {
        return object;
    }

    @Override
    public int measureLength() {
        return object.context().fieldCount();
    }

    @Override
    public Value append(Asked asked) {
        return gainFields(asked, "append");
    }

    @Override
    public Value insert(Asked asked) {
        return gainFields(asked, "insert");
    }

    private void registerEachNamedIn(List<Value> pairs) {
        for (int at = 0; at + 1 < pairs.size(); at += 2) {
            if (pairs.get(at) instanceof AnyWordValue field) {
                object.context().register(field.spelling());
            }
        }
    }

    private static List<Value> takeUpToEndMarker(List<Value> pairs) {
        int marker = pairs.indexOf(EndValue.end());
        return marker < 0 ? pairs : pairs.subList(0, marker + 1);
    }

    private static void refuseUnlessNamesField(Value key) {
        if (!(key instanceof WordValue || key instanceof SetWordValue)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, key);
        }
    }

    private Value gainFields(Asked asked, String nativeName) {
        if (object.context().isClosedToNewNames()) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        }
        if (asked.howManyTimes() == 0) {
            return object;
        }
        object.refuseHiddenFieldsIn(asked.given());
        if (asked.given() instanceof AnyWordValue only) {
            object.context().refuseFieldSpeltLikeItsOwnSelf(only);
            if (!object.context().holds(only.canonical())) {
                object.context().register(only.spelling(), UnsetValue.unset());
            }
            return object;
        }
        if (!(asked.given() instanceof BlockValue block)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked.given());
        }
        List<Value> pairs = takeUpToEndMarker(asked.pickWantedItemsFrom(block));
        for (int at = 0; at + 1 < pairs.size(); at += 2) {
            refuseUnlessNamesField(pairs.get(at));
            object.context().refuseFieldSpeltLikeItsOwnSelf(pairs.get(at));
        }
        registerEachNamedIn(pairs);
        for (int at = 0; at + 1 < pairs.size(); at += 2) {
            Value assigned = pairs.get(at + 1);
            if (pairs.get(at) instanceof AnyWordValue field) {
                ContextSlot slot = object.context().ownSlotFor(field.canonical());
                slot.requireAssignable();
                slot.setValue(assigned instanceof EndValue ? UnsetValue.unset() : assigned);
            }
        }
        return object;
    }
}
