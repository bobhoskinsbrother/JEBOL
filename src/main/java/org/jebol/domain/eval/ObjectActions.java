package org.jebol.domain.eval;

import org.jebol.domain.value.*;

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

    private static void refuseUnlessNamesField(Value key) {
        if (!(key instanceof WordValue || key instanceof SetWordValue || key instanceof EndValue)) {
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
                object.context().register(only.canonical(), UnsetValue.unset());
            }
            return object;
        }
        if (!(asked.given() instanceof BlockValue block)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, asked.given());
        }
        List<Value> pairs = asked.pickWantedItemsFrom(block);
        for (int at1 = 0; at1 + 1 < pairs.size(); at1 += 2) {
            refuseUnlessNamesField(pairs.get(at1));
            object.context().refuseFieldSpeltLikeItsOwnSelf(pairs.get(at1));
        }
        for (int at = 0; at + 1 < pairs.size() && !(pairs.get(at) instanceof EndValue); at += 2) {
            Value assigned = pairs.get(at + 1);
            if (pairs.get(at) instanceof AnyWordValue field) {
                object.context().register(field.canonical(),
                        assigned instanceof EndValue ? UnsetValue.unset() : assigned);
            }
            if (assigned instanceof EndValue) {
                break;
            }
        }
        return object;
    }
}
