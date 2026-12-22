package org.jebol.domain.value;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;

public record VectorValue(VectorStorage storage, int index) implements RebolSeries {

    @Override
    public Value randomise(RandomDraw draw) {
        for (int remaining = lengthFromHere(); remaining > 1; remaining--) {
            int chosen = index + draw.below(remaining);
            int last = index + remaining - 1;
            long held = storage.at(chosen);
            storage.set(chosen, storage.at(last));
            storage.set(last, held);
        }
        return this;
    }

    @Override
    public Value pickAtRandom(RandomDraw draw) {
        throw Raised.of(EvaluationFailure.BAD_REFINES);
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        throw Raised.of(EvaluationFailure.BAD_REFINES);
    }

    public VectorValue {
        if (storage == null) {
            throw new IllegalArgumentException("a vector value needs storage");
        }
        if (index < 1) {
            throw new IllegalArgumentException("index " + index + " is under 1");
        }
    }

    public static VectorValue hold(VectorKind kind, long... stored) {
        return new VectorValue(VectorStorage.hold(kind, stored), 1);
    }

    @Override
    public boolean isProtected() {
        return storage.isProtected();
    }

    @Override
    public List<Value> listItems() {
        return listRemaining();
    }

    @Override
    public Value copy(boolean deeply, Set<Datatype> kinds) {
        return copyFirst(lengthFromHere());
    }

    public VectorValue copyFirst(int howMany) {
        VectorStorage made = new VectorStorage(kind(), 0);
        for (int at = 0; at < howMany; at++) {
            made.append(storage.at(index + at));
        }
        return new VectorValue(made, 1);
    }

    @Override
    public Value calculate(Value right, ArithmeticOperation operation) {
        return VectorMath.calculate(this, right, operation);
    }


    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        refuseWhatItCannotTake(right, operation);
        return VectorMath.calculate(this, right, operation);
    }

    private void refuseWhatItCannotTake(Value right, BitwiseOperation operation) {
        if (!(right instanceof VectorValue) && !(right instanceof IntegerValue)) {
            throw Raised.cannotUseAction(this, operation.actionName());
        }
    }

    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        if (!(other instanceof VectorValue theirs)) {
            return false;
        }
        if (kind().measures() != theirs.kind().measures()) {
            throw Raised.of(EvaluationFailure.NOT_SAME_TYPE);
        }
        return compareWith(theirs) == 0;
    }

    public VectorKind kind() {
        return storage.kind();
    }

    @Override
    public Value readItemAt(int oneBasedIndex) {
        return kind().read(storage.at(oneBasedIndex));
    }

    @Override
    public Value pickBy(Value selector) {
        if (selector instanceof PercentValue) {
            throw Raised.cannotUseAction(this, "pick");
        }
        return RebolSeries.super.pickBy(selector);
    }

    @Override
    public Value copyFront(int howMany, boolean deeply, Set<Datatype> kinds) {
        return copyFirst(howMany);
    }

    @Override
    public RebolSeries reverseFront(int howMany) {
        for (int at = 0; at < howMany / 2; at++) {
            int near = index + at;
            int far = index + howMany - 1 - at;
            long held = storage.at(near);
            storage.set(near, storage.at(far));
            storage.set(far, held);
        }
        return this;
    }

    public List<Value> listRemaining() {
        List<Value> found = new ArrayList<>();
        for (int at = index; at <= storage.length(); at++) {
            found.add(readItemAt(at));
        }
        return found;
    }

    public byte[] readOctetsFromHere() {
        VectorKind kind = kind();
        byte[] octets = new byte[lengthFromHere() * kind.bytes()];
        int written = 0;
        for (int at = index; at <= storage.length(); at++) {
            byte[] one = kind.elementOctets(storage.at(at));
            System.arraycopy(one, 0, octets, written, one.length);
            written += one.length;
        }
        return octets;
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    public static final Datatype TYPE = new VectorDatatype();

    @Override
    public Value make(Value spec, Maker maker) {
        throw TYPE.refuse(spec);
    }

    private static final class VectorDatatype extends SeriesDatatype {

        private static final int BYTES_VECTORS_NUMBER_TAKES = 4;

        VectorDatatype() {
            super("vector");
        }

        @Override
        public Value makeFrom(Value spec, Maker maker) {
            return switch (spec) {
                case IntegerValue(long magnitude) -> ofSize(spec, magnitude);
                case DecimalValue number -> ofSize(spec, readSize(number));
                case BinaryValue bytes -> VectorSpec.ofOctets(bytes);
                case VectorValue already -> already.copyFirst(already.lengthFromHere());
                case AnyBlockValue block -> VectorSpec.readMakeSpec(block.remaining(), maker::readSimpleValue)
                        .<Value>map(made -> made)
                        .orElseThrow(() -> refuse(spec));
                default -> throw refuse(spec);
            };
        }

        private static long readSize(DecimalValue number) {
            if (Double.isNaN(number.quantity())) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, number);
            }
            return (long) number.quantity();
        }

        private Value ofSize(Value spec, long howMany) {
            refuseMoreRoomThanFits(howMany, BYTES_VECTORS_NUMBER_TAKES);
            if (howMany < 0) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, spec);
            }
            return allocateWithinHost(() -> VectorSpec.ofSize((int) howMany));
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return switch (from) {
                case VectorValue already -> already;
                case BinaryValue octets -> VectorSpec.ofOctets(octets);
                case AnyBlockValue block -> VectorSpec.readMakeSpec(
                                block.remaining(), UnaryOperator.identity())
                        .<Value>map(made -> made)
                        .orElseThrow(() -> refuse(from));
                default -> throw refuse(from);
            };
        }
    }

    @Override
    public int storageLength() {
        return storage.length();
    }

    @Override
    public VectorValue atIndex(int oneBasedIndex) {
        return new VectorValue(storage, oneBasedIndex);
    }

    @Override
    public VectorValue head() {
        return atIndex(1);
    }

    @Override
    public VectorValue tail() {
        return atIndex(storage.length() + 1);
    }

    @Override
    public boolean sharesStorageWith(RebolSeries other) {
        return other instanceof VectorValue vector && vector.storage == storage;
    }

    public int compareWith(VectorValue other) {
        if (kind().measures() != other.kind().measures()) {
            throw new IllegalArgumentException("a counting vector and a measuring one");
        }
        int shared = Math.min(lengthFromHere(), other.lengthFromHere());
        for (int step = 0; step < shared; step++) {
            int order = compareOneElement(other, step);
            if (order != 0) {
                return order;
            }
        }
        return Integer.compare(lengthFromHere(), other.lengthFromHere());
    }

    private int compareOneElement(VectorValue other, int step) {
        long mine = storage.at(index + step);
        long theirs = other.storage.at(other.index + step);
        if (kind().measures()) {
            double ours = kind().asDecimal(mine);
            double yours = other.kind().asDecimal(theirs);
            return (ours > yours ? 1 : 0) - (ours < yours ? 1 : 0);
        }
        boolean mineIsUnsigned = !kind().isSigned();
        boolean theirsIsUnsigned = !other.kind().isSigned();
        if (mineIsUnsigned == theirsIsUnsigned) {
            return mineIsUnsigned
                    ? Long.compareUnsigned(mine, theirs)
                    : Long.compare(mine, theirs);
        }
        boolean mineIsNegative = !mineIsUnsigned && mine < 0;
        boolean theirsIsNegative = !theirsIsUnsigned && theirs < 0;
        if (mineIsNegative != theirsIsNegative) {
            return mineIsNegative ? -1 : 1;
        }
        return mineIsNegative
                ? Long.compare(mine, theirs)
                : Long.compareUnsigned(mine, theirs);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof VectorValue vector)) {
            return false;
        }
        if (kind().measures() != vector.kind().measures()) {
            return false;
        }
        return compareWith(vector) == 0;
    }

    @Override
    public int hashCode() {
        int hash = 7;
        for (int at = index; at <= storage.length(); at++) {
            hash = hash * 31 + Long.hashCode(storage.at(at));
        }
        return hash;
    }

    @Override
    public String toString() {
        return "vector!@" + index;
    }
}
