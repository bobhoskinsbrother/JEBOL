package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.PathValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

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
