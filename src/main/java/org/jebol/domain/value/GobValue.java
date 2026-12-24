package org.jebol.domain.value;

import org.jebol.domain.eval.GobPath;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public record GobValue(GobStorage storage, int index) implements RebolSeries {

    private static final int ONE_CHILD = 1;

    public GobValue {
        if (storage == null) {
            throw new IllegalArgumentException("a gob value needs storage");
        }
    }

    public long positionCountedAsUnsigned() {
        return Integer.toUnsignedLong(index);
    }

    public int findPositionWithinPane() {
        long counted = Integer.toUnsignedLong(index - 1) + 1;
        return (int) Math.min(Math.max(counted, 1), storage.length() + 1L);
    }

    public static GobValue empty() {
        return new GobValue(new GobStorage(), 1);
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    public static final Datatype TYPE = new GobDatatype();

    private static final class GobDatatype extends Datatype {

        GobDatatype() {
            super("gob");
        }

        @Override
        public Value makeFrom(Value spec, Maker maker) {
            return empty().fillFrom(spec, maker);
        }

        @Override
        public Value convert(Value value, Maker maker) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, this);
        }
    }

    @Override
    public Value make(Value spec, Maker maker) {
        return copyWithoutChildren().fillFrom(spec, maker);
    }

    private GobValue copyWithoutChildren() {
        return new GobValue(storage.copyWithoutPane(), 1);
    }

    private GobValue fillFrom(Value spec, Maker maker) {
        switch (spec) {
            case GobValue cloned -> {
                return cloned.copyWithoutChildren();
            }
            case PairValue size -> storage.size(size);
            case BlockValue fields -> setFields(fields.remaining(), maker);
            default -> throw TYPE.refuse(spec);
        }
        return this;
    }

    private void setFields(List<Value> spec, Maker maker) {
        for (int at = 0; at < spec.size(); at += 2) {
            Value name = spec.get(at);
            if (!(name instanceof SetWordValue field)) {
                throw Raised.of(EvaluationFailure.EXPECT_VAL, SetWordValue.TYPE, name.datatype());
            }
            Value given = at + 1 < spec.size() ? spec.get(at + 1) : UnsetValue.unset();
            if (given instanceof UnsetValue || given instanceof SetWordValue) {
                throw Raised.of(EvaluationFailure.NEED_VALUE, field);
            }
            Value written = maker.readSimpleValue(given);
            if (!GobPath.accepts(storage, field.canonical(), written)) {
                throw Raised.of(EvaluationFailure.BAD_FIELD_SET, field, written.datatype());
            }
        }
    }

    @Override
    public RebolSeries skip(long steps) {
        return atIndex((int) (index + steps));
    }

    @Override
    public Value readItemAt(int positionFromHead) {
        return storage.readChildAt(positionFromHead);
    }

    @Override
    public Value copyFront(int howMany, boolean deeply, Set<Datatype> kinds) {
        throw Raised.cannotUseAction(this, "copy");
    }

    public GobValue reverseChildren() {
        storage.turnRound();
        return this;
    }

    @Override
    public Value pick(int oneBasedPosition) {
        return countToChild(oneBasedPosition);
    }

    @Override
    public Value pickBy(Value selector) {
        boolean isCount = selector instanceof IntegerValue || selector instanceof DecimalValue;
        boolean isNothingInNothing = selector instanceof NoneValue && storage.length() == 0;
        if (!isCount && !isNothingInNothing) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, selector);
        }
        return storage.length() == 0 ? NoneValue.none() : countToChild(Int32.read(selector));
    }

    public Value countToChild(long count) {
        long at = index - 1 + count;
        return at < 1 || at > storage.length()
                ? NoneValue.none()
                : storage.readChildAt((int) at);
    }

    public Value takeChildren(Optional<Value> part) {
        int wanted = part.map(Int32::readPosition).orElse(ONE_CHILD);
        if (atTail()) {
            return NoneValue.none();
        }
        List<Value> taken = List.copyOf(listItems().subList(0, limitToWhatIsLeft(wanted)));
        storage.removeChildren(index, taken.size());
        return part.isEmpty() ? taken.get(0) : BlockValue.of(taken);
    }

    public GobValue removeChildren(Optional<Value> part) {
        storage.removeChildren(findPositionWithinPane(),
                limitToWhatIsLeft(part.map(Int32::readPosition).orElse(ONE_CHILD)));
        return this;
    }

    private int limitToWhatIsLeft(int wanted) {
        return Math.max(0, Math.min(wanted, lengthFromHere()));
    }

    @Override
    public int storageLength() {
        return storage.length();
    }

    @Override
    public int lengthFromHere() {
        return storage.length() + 1 - findPositionWithinPane();
    }

    @Override
    public boolean atTail() {
        return lengthFromHere() == 0;
    }

    @Override
    public boolean isPastEnd() {
        return positionCountedAsUnsigned() > storage.length() + 1L || index < 1;
    }

    @Override
    public List<Value> listItems() {
        return storage.pane().subList(findPositionWithinPane() - 1, storage.length());
    }

    @Override
    public GobValue atIndex(int oneBasedIndex) {
        return new GobValue(storage, oneBasedIndex);
    }

    @Override
    public GobValue head() {
        return atIndex(1);
    }

    @Override
    public GobValue tail() {
        return atIndex(storage.length() + 1);
    }

    @Override
    public boolean sharesStorageWith(RebolSeries other) {
        return other instanceof GobValue gob && gob.storage == storage;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof GobValue(GobStorage storage1, int index1)
                && storage1 == storage
                && index1 == index;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(storage) * 31 + index;
    }

    @Override
    public String toString() {
        return "gob " + storage.offset() + " @" + index;
    }
}
