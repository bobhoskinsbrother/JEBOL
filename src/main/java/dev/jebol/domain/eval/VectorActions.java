package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;

public final class VectorActions extends SeriesActions {

    private final VectorValue vector;

    public VectorActions(VectorValue vector) {
        this.vector = vector;
    }

    @Override
    VectorValue held() {
        return vector;
    }

    @Override
    public Value poke(Value position, Value written) {
        if (VectorPath.isPosition(position)) {
            findPokedStoragePosition(position);
        }
        VectorPath.write(vector, position, written);
        return written;
    }

    @Override
    public void takeOutFrom(int oneBasedIndex, int howMany) {
        vector.storage().removeFrom(oneBasedIndex, howMany);
    }

    @Override
    public void moveItems(int fromIndex, int toIndex, int howMany) {
        vector.storage().moveItems(fromIndex, toIndex, howMany);
    }

    @Override
    Value ofSameKindHolding(List<Value> items) {
        VectorStorage made = new VectorStorage(vector.kind(), 0);
        items.forEach(number ->
                made.append(VectorPath.encodeForStorage(vector.kind(), number)));
        return new VectorValue(made, 1);
    }

    @Override
    public Value clear() {
        vector.storage().clearFrom(vector.index());
        return vector;
    }

    @Override
    public Value append(Asked asked) {
        encodeNumbersAdded(asked).forEach(vector.storage()::append);
        return vector.head();
    }

    @Override
    public Value insert(Asked asked) {
        VectorValue held = (VectorValue) vector.clampToTail();
        List<Long> numbers = encodeNumbersAdded(asked);
        held.storage().insertAllAt(held.index(), numbers);
        return held.atIndex(held.index() + numbers.size());
    }

    private List<Long> encodeNumbersAdded(Asked asked) {
        return collectNumbersAddedBy(asked).stream()
                .map(number -> VectorPath.encodeForStorage(vector.kind(), number))
                .collect(Lists.snapshot());
    }

    private List<Value> collectNumbersAddedBy(Asked asked) {
        List<Value> once = vector.kind().collectNumbersContributedBy(asked.given(), asked.partAsked());
        List<Value> added = new ArrayList<>();
        for (int round = 0; round < asked.howManyTimes(); round++) {
            added.addAll(once);
        }
        return added;
    }
}
