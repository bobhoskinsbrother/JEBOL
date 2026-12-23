package org.jebol.domain.value;

import java.util.List;
import java.util.Set;

public sealed interface RebolSeries extends Value
        permits AnyStringValue, BinaryValue, AnyBlockValue, ImageValue, GobValue, VectorValue {

    int index();

    int storageLength();

    RebolSeries atIndex(int oneBasedIndex);

    boolean sharesStorageWith(RebolSeries other);

    Value readItemAt(int positionFromHead);

    RebolSeries reverseFront(int howMany);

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

    default RebolSeries reversedFromHere() {
        return reverseFront(lengthFromHere());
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

    default RebolSeries reachBackIfNegative(long wanted) {
        if (wanted >= 0) {
            return this;
        }
        int reaching = (int) Math.min(-wanted, index() - 1L);
        return atIndex(index() - reaching);
    }

    @Override
    default Value pick(int oneBasedPosition) {
        if (oneBasedPosition == 0) {
            return NoneValue.none();
        }
        int counted = oneBasedPosition < 0 ? oneBasedPosition + 1 : oneBasedPosition;
        int at = index() + counted - 1;
        if (at < 1 || at > storageLength()) {
            return NoneValue.none();
        }
        return readItemAt(at);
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

    default long findPositionNamedBy(Value given, boolean countingFromOne) {
        return switch (given) {
            case PairValue ignored -> throw Raised.of(EvaluationFailure.INVALID_ARG, given);
            case IntegerValue number -> number.magnitude();
            case AnyDecimalValue number -> (long) number.quantity();
            case LogicValue yesOrNo -> (yesOrNo.isTruthy() ? 1 : 2) - (countingFromOne ? 0 : 1);
            default -> 1;
        };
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

    default RebolSeries earlierSeries(RebolSeries other) {
        return other.index() < index() ? other : this;
    }

    default long countUpTo(Value howMuch) {
        if (howMuch instanceof IntegerValue count) {
            if (count.magnitude() < Integer.MIN_VALUE
                    || count.magnitude() > Integer.MAX_VALUE) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, count);
            }
            return count.magnitude();
        }
        if (howMuch instanceof DecimalValue count) {
            return (long) count.quantity();
        }
        if (!(howMuch instanceof RebolSeries upTo) || !sharesStorageWith(upTo)) {
            throw Raised.of(EvaluationFailure.INVALID_PART, howMuch);
        }
        return Math.abs(upTo.index() - index());
    }
}
