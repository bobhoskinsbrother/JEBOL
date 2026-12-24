package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.List;

abstract class BlockBuildingNative extends DefaultNative {

    protected Value readWordOrPath(Value source, Evaluator evaluator, Context context) {
        return switch (source) {
            case WordValue word -> word.findBoundSlot().value();
            case PathValue path -> evaluator.pathValueIn(path, context);
            default -> source;
        };
    }

    protected Value splice(AnyBlockValue built, AnyBlockValue target) {
        List<Value> items = built.remaining();
        target.storage().spliceInAt(target.index(), items, built.storage(), built.index());
        return target.atIndex(target.index() + items.size());
    }
}
