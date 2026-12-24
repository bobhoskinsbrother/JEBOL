package org.jebol.domain.eval;

import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;

abstract class SeriesActions implements Actions {

    abstract RebolSeries held();

    abstract Value ofSameKindHolding(List<Value> items);

    @Override
    public Value subject() {
        return held();
    }

    @Override
    public int measureLength() {
        return held().lengthFromHere();
    }

    @Override
    public Value remove(long howMany) {
        int removed = (int) Math.min(howMany, held().lengthFromHere());
        if (removed > 0) {
            takeOutFrom(held().index(), removed);
        }
        return held();
    }

    @Override
    public abstract void takeOutFrom(int oneBasedIndex, int howMany);

    @Override
    public Value takeSeveral(long wanted) {
        int from = Math.min(held().index(), held().storageLength() + 1);
        int howMany = (int) Math.min(wanted, held().lengthFromHere());
        List<Value> taken = List.copyOf(
                held().viewItemsFromHead().subList(from - 1, from - 1 + howMany));
        takeOutFrom(from, howMany);
        return ofSameKindHolding(taken);
    }

    @Override
    public Value takeOne() {
        if (held().lengthFromHere() == 0) {
            return NoneValue.none();
        }
        Value taken = held().readItemAt(held().index());
        takeOutFrom(held().index(), 1);
        return taken;
    }

    int findPokedStoragePosition(Value position) {
        int at = held().findPlaceCounted(Int32.readPosition(position));
        if (at == RebolSeries.NO_PLACE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, position);
        }
        return at;
    }

    Value clearFromHere() {
        takeOutFrom(held().index(), held().lengthFromHere());
        return held();
    }
}
