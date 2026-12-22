package org.jebol.domain.value;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The two ways a vector is written down, read back into a vector.
 *
 * <p>{@code Construct_Vector} reads the short form a vector molds as,
 * {@code #(int32! [1 2 3] 3)}, and {@code Make_Vector_Spec} reads the longer
 * one MAKE takes, which still accepts the spelling Rebol used before the type
 * names existed: {@code [unsigned integer! 32 4 [1 2]]}.
 *
 * <p>Both answer nothing rather than raising when the shape of the spec will
 * not do, because what the caller says about it differs: the reader calls it
 * a malformed construct and MAKE calls it a bad argument. Two faults raise in
 * both forms instead, as in R3: data that is not a number is
 * {@code invalid-arg} naming it, and a position under one is
 * {@code out-of-range}. A position past the tail is kept.
 */
public final class VectorSpec {

    private static final VectorKind WHEN_NOTHING_SAYS_OTHERWISE = VectorKind.INT32;
    private static final VectorKind WIDEST_WHOLE_NUMBER = VectorKind.INT64;
    private static final VectorKind WIDEST_DECIMAL = VectorKind.FLOAT64;

    private VectorSpec() {
    }

    /**
     * The construction form, which names a type and then optionally data and a
     * position.
     *
     * <p>{@code #(vector! uint8! [1 2 3])} is allowed as well, because MOLD/ALL
     * of a series writes the datatype first and the vector's own molding is the
     * one place that does not.
     */
    public static Optional<VectorValue> readConstruction(List<Value> parts) {
        List<Value> rest = parts;
        if (!rest.isEmpty() && Lists.first(rest) instanceof AnyWordValue leading
                && "vector!".equals(leading.canonical())) {
            rest = rest.subList(1, rest.size());
        }
        if (rest.isEmpty() || !(Lists.first(rest) instanceof AnyWordValue word)) {
            return Optional.empty();
        }
        Optional<VectorKind> kind = VectorKind.findKindNamed(word.spelling());
        if (kind.isEmpty()) {
            return Optional.empty();
        }
        return assembleConstructed(kind.get(), rest.subList(1, rest.size()));
    }

    private static Optional<VectorValue> assembleConstructed(VectorKind kind, List<Value> parts) {
        if (parts.isEmpty()) {
            return fillLeavingZeros(kind, 0, null, 1);
        }
        Value data = Lists.first(parts);
        if (!(data instanceof BlockValue || data instanceof BinaryValue)) {
            return Optional.empty();
        }
        int position = parts.size() > 1 && parts.get(1) instanceof IntegerValue(long where)
                ? refusePositionUnderOne(parts.get(1), where)
                : 1;
        return fillLeavingZeros(kind, countOffered(kind, data), data, position);
    }

    /**
     * The MAKE form, which may name a type or spell one out.
     *
     * <p>{@code resolveGetWord} is how {@code [uint8! :size :data :index]}
     * works: MAKE looks each get-word up where the spec block was written, and
     * the construction form has no context to look anything up in.
     */
    public static Optional<VectorValue> readMakeSpec(List<Value> parts,
            UnaryOperator<Value> resolveGetWord) {

        if (parts.isEmpty()) {
            return Optional.of(makeEmpty(WHEN_NOTHING_SAYS_OTHERWISE));
        }
        Value leading = Lists.first(parts);
        if (leading instanceof IntegerValue || leading instanceof AnyDecimalValue) {
            return fillLeavingZeros(
                    leading instanceof IntegerValue
                    ? WIDEST_WHOLE_NUMBER
                    : WIDEST_DECIMAL, parts.size(), BlockValue.of(parts), 1);
        }
        if (!(leading instanceof WordValue word)) {
            return Optional.empty();
        }
        Optional<VectorKind> byName = VectorKind.findKindNamed(word.spelling());
        if (byName.isPresent()) {
            return assemble(byName.get(), parts.subList(1, parts.size()), resolveGetWord);
        }
        return readSpelledOutSpec(parts, resolveGetWord);
    }

    private static Optional<VectorValue> readSpelledOutSpec(List<Value> parts,
            UnaryOperator<Value> resolveGetWord) {

        int at = 0;
        Boolean unsigned = null;
        if (parts.get(at) instanceof WordValue sign) {
            if ("unsigned".equals(sign.canonical())) {
                unsigned = true;
                at++;
            } else if ("signed".equals(sign.canonical())) {
                unsigned = false;
                at++;
            }
        }
        if (at >= parts.size() || !(parts.get(at) instanceof WordValue word)) {
            return Optional.empty();
        }
        boolean wantsDecimals;
        if ("integer!".equals(word.canonical())) {
            wantsDecimals = false;
        } else if ("decimal!".equals(word.canonical())) {
            wantsDecimals = true;
            if (Boolean.TRUE.equals(unsigned)) {
                return Optional.empty();
            }
        } else {
            return Optional.empty();
        }
        at++;
        if (at >= parts.size() || !(parts.get(at) instanceof IntegerValue(long magnitude))) {
            return Optional.empty();
        }
        Optional<VectorKind> kind = VectorKind.of(
                wantsDecimals, Boolean.TRUE.equals(unsigned), (int) magnitude);
        if (kind.isEmpty()) {
            return Optional.empty();
        }
        return assemble(kind.get(), parts.subList(at + 1, parts.size()), resolveGetWord);
    }

    private static Optional<VectorValue> assemble(VectorKind kind, List<Value> parts,
                                                  UnaryOperator<Value> resolveGetWord) {

        int at = 0;
        int howMany = 0;
        Value data = null;
        int position = 1;

        Value looking = lookUp(parts, at, resolveGetWord);
        if (looking instanceof IntegerValue(long magnitude1)) {
            if (magnitude1 < 0) {
                return Optional.empty();
            }
            howMany = (int) magnitude1;
            looking = lookUp(parts, ++at, resolveGetWord);
        }
        if (looking instanceof BlockValue || looking instanceof BinaryValue) {
            int offered = countOffered(kind, looking);
            if (howMany == 0) {
                howMany = offered;
            }
            data = looking;
            looking = lookUp(parts, ++at, resolveGetWord);
        }
        if (looking instanceof IntegerValue(long magnitude)) {
            position = refusePositionUnderOne(looking, magnitude);
            looking = lookUp(parts, ++at, resolveGetWord);
        } else if (looking instanceof AnyDecimalValue where) {
            position = refusePositionUnderOne(looking, (long) where.quantity());
            looking = lookUp(parts, ++at, resolveGetWord);
        }
        if (looking != null) {
            return Optional.empty();
        }
        return fillLeavingZeros(kind, howMany, data, position);
    }

    private static int refusePositionUnderOne(Value written, long position) {
        if (position < 1 || position > Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, written);
        }
        return (int) position;
    }

    private static void refuseWhatIsNotNumber(List<Value> numbers) {
        for (Value number : numbers) {
            if (!(number instanceof IntegerValue || number instanceof AnyDecimalValue
                    || number instanceof CharacterValue)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, number);
            }
        }
    }

    private static Value lookUp(List<Value> parts, int at,
                                UnaryOperator<Value> resolveGetWord) {

        if (at >= parts.size()) {
            return null;
        }
        Value written = parts.get(at);
        return written instanceof GetWordValue
                ? resolveGetWord.apply(written)
                : written;
    }

    private static int countOffered(VectorKind kind, Value data) {
        if (data instanceof AnyBlockValue block) {
            return block.lengthFromHere();
        }
        return ((BinaryValue) data).lengthFromHere() / kind.bytes();
    }

    private static Optional<VectorValue> fillLeavingZeros(
            VectorKind kind, int howMany, Value data,
            int position) {

        VectorStorage storage = new VectorStorage(kind, howMany);
        if (data instanceof AnyBlockValue block) {
            List<Value> numbers = block.remaining();
            refuseWhatIsNotNumber(numbers);
            for (int at = 0; at < Math.min(numbers.size(), howMany); at++) {
                try {
                    storage.set(at + 1, kind.encodeForStorage(numbers.get(at)));
                } catch (IllegalArgumentException notNumber) {
                    return Optional.empty();
                }
            }
        } else if (data instanceof BinaryValue bytes) {
            byte[] octets = bytes.octetsFromHere();
            int fitting = Math.min(howMany, octets.length / kind.bytes());
            for (int at = 0; at < fitting; at++) {
                storage.set(at + 1, kind.fromOctets(octets, at * kind.bytes()));
            }
        }
        return Optional.of(new VectorValue(storage, position));
    }

    private static VectorValue makeEmpty(VectorKind kind) {
        return new VectorValue(new VectorStorage(kind, 0), 1);
    }

    /** {@code make vector! 4}, which is four signed 32-bit zeros. */
    public static VectorValue ofSize(int howMany) {
        return new VectorValue(new VectorStorage(WHEN_NOTHING_SAYS_OTHERWISE, howMany), 1);
    }

    /** {@code to vector! #{01FF}}, which reads the bytes as unsigned octets. */
    public static VectorValue ofOctets(BinaryValue bytes) {
        byte[] octets = bytes.octetsFromHere();
        VectorStorage storage = new VectorStorage(VectorKind.UINT8, octets.length);
        for (int at = 0; at < octets.length; at++) {
            storage.set(at + 1, Byte.toUnsignedLong(octets[at]));
        }
        return new VectorValue(storage, 1);
    }
}
