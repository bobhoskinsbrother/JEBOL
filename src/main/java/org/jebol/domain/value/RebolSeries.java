package org.jebol.domain.value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public sealed interface RebolSeries extends Value
        permits AnyStringValue, BinaryValue, AnyBlockValue, ImageValue, GobValue, VectorValue {

    int NO_PLACE = 0;

    int index();

    int storageLength();

    RebolSeries atIndex(int oneBasedIndex);

    boolean sharesStorageWith(RebolSeries other);

    Value readItemAt(int positionFromHead);

    default RebolSeries reverseFront(int howMany) {
        throw Raised.cannotUseAction(this, "reverse");
    }

    Value copyFront(int howMany, boolean deeply, Set<Datatype> kinds);

    @Override
    default Value copyAsMember(boolean deeply, Set<Datatype> kinds) {
        if (!kinds.contains(datatype())) {
            return this;
        }
        Value wholeSeries = atIndex(1).copy(deeply, deeply ? kinds : Copying.NOTHING_INSIDE);
        return wholeSeries instanceof RebolSeries copied ? copied.atIndex(index()) : wholeSeries;
    }

    default List<Value> viewItemsFromHead() {
        return SeriesView.of(storageLength(), at -> readItemAt(at + 1));
    }

    default RebolSeries swapFirstItemWith(RebolSeries there) {
        if (!atTail() && !there.atTail()) {
            Value mine = readItemAt(index());
            putItemAt(index(), there.readItemAt(there.index()));
            there.putItemAt(there.index(), mine);
        }
        return this;
    }

    default void putItemAt(int positionFromHead, Value item) {
        throw Raised.cannotUseAction(this, "swap");
    }

    default RebolSeries clampToTail() {
        int tail = storageLength() + 1;
        return index() > tail ? atIndex(tail) : this;
    }

    @Override
    default Value pick(int oneBasedPosition) {
        int at = findPlaceCounted(oneBasedPosition);
        return at == NO_PLACE ? NoneValue.none() : readItemAt(at);
    }

    default int findPlaceCounted(int fromOneOrBackwards) {
        long at = (long) index() + (fromOneOrBackwards < 0 ? fromOneOrBackwards : fromOneOrBackwards - 1);
        return fromOneOrBackwards == 0 || at < 1 || at > storageLength() ? NO_PLACE : (int) at;
    }

    default int lengthFromHere() {
        return Math.max(0, storageLength() - index() + 1);
    }

    default boolean isPastEnd() {
        return index() > storageLength() + 1;
    }

    default boolean atHead() {
        return index() == 1;
    }

    @Override
    default boolean atTail() {
        return index() >= storageLength() + 1;
    }

    default RebolSeries atClamped(long wanted) {
        return atIndex((int) Math.max(1, Math.min(wanted, storageLength() + 1L)));
    }

    default RebolSeries skip(long steps) {
        return atClamped(index() + steps);
    }

    default long countStepsTo(Value place, boolean countingRowsFromOne) {
        return Int32.readPosition(place);
    }

    @Override
    default Value pickBy(Value selector) {
        return selector instanceof IntegerValue || selector instanceof AnyDecimalValue
                ? Value.super.pickBy(selector)
                : refuseSelector(selector);
    }

    private static Value refuseSelector(Value selector) {
        throw Raised.of(EvaluationFailure.INVALID_ARG, selector);
    }

    default RebolSeries head() {
        return atIndex(1);
    }

    default RebolSeries tail() {
        return atIndex(storageLength() + 1);
    }

    default void refuseNeedleItCannotHold(Value needle, String nativeName) {
    }

    default SeriesPart measurePart(Optional<Value> limit) {
        return limit.filter(given -> !(given instanceof NoneValue))
                .map(this::partUpTo)
                .orElseGet(this::partToTail);
    }

    default SeriesPart partToTail() {
        return new SeriesPart(this, lengthFromHere());
    }

    default SeriesPart partUpTo(Value limit) {
        long steps = countStepsUpTo(limit);
        if (steps >= 0) {
            return new SeriesPart(this, (int) Math.min(steps, lengthFromHere()));
        }
        int reaching = (int) Math.min(-steps, index() - 1L);
        RebolSeries start = atIndex(Math.min(index() - reaching, storageLength() + 1));
        return new SeriesPart(start, Math.min(reaching, start.lengthFromHere()));
    }

    default long countStepsUpTo(Value limit) {
        return switch (limit) {
            case IntegerValue whole -> Int32.read(whole);
            case DecimalValue fraction -> Int32.read(fraction);
            case RebolSeries upTo when upTo.datatype() == datatype() && sharesStorageWith(upTo) ->
                    (long) upTo.index() - index();
            default -> throw Raised.of(EvaluationFailure.INVALID_PART, limit);
        };
    }
}
