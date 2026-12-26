package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class MapEachWalk extends EachWalk {

    private static final int PAIR_WIDTH = 2;
    private static final boolean MINDING_CASE = true;

    private final MapValue map;
    private final List<Value> keys;
    private int keysAddedBefore;
    private int removed;

    MapEachWalk(MapValue map) {
        this.map = map;
        this.keys = new ArrayList<>(map.keys());
        this.keysAddedBefore = map.countKeysAdded();
    }

    @Override
    int length() {
        if (map.countKeysAdded() != keysAddedBefore) {
            keysAddedBefore = map.countKeysAdded();
            Set<Value> known = new HashSet<>(keys);
            map.keys().stream().filter(key -> !known.contains(key)).forEach(keys::add);
        }
        return keys.size() * PAIR_WIDTH;
    }

    @Override
    int skipRemoved(int at) {
        int reached = at;
        while (reached < length() && !map.holds(keyAt(reached), MINDING_CASE)) {
            reached += PAIR_WIDTH - reached % PAIR_WIDTH;
        }
        return reached;
    }

    @Override
    Value readFor(AnyWordValue name, int at, int howManyTaken) {
        return switch (howManyTaken) {
            case 0 -> keyAt(at);
            case 1 -> map.select(keyAt(at), MINDING_CASE);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, name);
        };
    }

    @Override
    int step(int at, int howManyTaken, boolean isLastName) {
        return howManyTaken == 0 && isLastName ? at + PAIR_WIDTH : at + 1;
    }

    @Override
    Value markPlace(int at) {
        return map;
    }

    @Override
    void refuseRemovalIfProtected() {
        map.requireChangeable();
    }

    @Override
    void dropRound() {
        Value key = keyAt(roundStart());
        if (map.holds(key, MINDING_CASE)) {
            map.remove(key);
            removed++;
        }
    }

    @Override
    int countRemoved() {
        return removed;
    }

    private Value keyAt(int at) {
        return keys.get(at / PAIR_WIDTH);
    }
}
