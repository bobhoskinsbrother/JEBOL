package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ContextSlot;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.List;

abstract class EachWalk {

    private List<AnyWordValue> names = List.of();
    private final List<ContextSlot> slots = new ArrayList<>();
    private Context locals;
    private AnyBlockValue body;
    private int roundStart;
    private int next;

    static EachWalk over(Value walked, List<AnyWordValue> names, AnyBlockValue body, Context within) {
        EachWalk walk = makeWalk(walked);
        walk.names = names;
        walk.locals = Context.loopFrameOf(within);
        names.forEach(name -> walk.slots.add(walk.locals.register(name.spelling())));
        walk.body = Binder.bindCopyOfWhatTargetHoldsItself(body, walk.locals);
        return walk;
    }

    private static EachWalk makeWalk(Value walked) {
        return switch (walked) {
            case MapValue map -> new MapEachWalk(map);
            case RebolSeries series -> new SeriesEachWalk(series);
            default -> new FieldEachWalk(walked, walked.fieldsAsContext()
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, walked)));
        };
    }

    abstract int length();

    abstract Value readFor(AnyWordValue name, int at, int howManyTaken);

    abstract int step(int at, int howManyTaken, boolean isLastName);

    abstract Value markPlace(int at);

    int skipRemoved(int at) {
        return at;
    }

    void refuseRemovalIfProtected() {
    }

    void keepRound() {
    }

    void dropRound() {
    }

    void closeGap() {
    }

    int countRemoved() {
        return 0;
    }

    final boolean hasMore() {
        next = skipRemoved(next);
        return next < length();
    }

    final void beginRound() {
        roundStart = next;
        int taken = 0;
        for (int at = 0; at < names.size(); at++) {
            AnyWordValue name = names.get(at);
            if (name instanceof SetWordValue) {
                slots.get(at).setBeneathAnyProtection(markPlace(next));
            } else if (next < length()) {
                slots.get(at).setBeneathAnyProtection(readFor(name, next, taken));
                next = step(next, taken, at == names.size() - 1);
                taken++;
            } else {
                slots.get(at).setBeneathAnyProtection(NoneValue.none());
            }
        }
        if (next == roundStart) {
            next++;
        }
    }

    final int roundStart() {
        return roundStart;
    }

    final int next() {
        return next;
    }

    final Context locals() {
        return locals;
    }

    final AnyBlockValue body() {
        return body;
    }
}
