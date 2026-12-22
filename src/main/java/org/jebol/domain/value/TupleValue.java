package org.jebol.domain.value;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Up to twelve octets, written {@code 100.150.150}, with zeros behind them.
 *
 * <p>Used for colours, version numbers and addresses. The count of dots is
 * what separates a tuple from a decimal: one dot is a decimal, two or more is
 * a tuple, and the digits between them play no part.
 *
 * <p>Two lengths, and nearly everything about a tuple follows from the gap
 * between them. The kept length is how many octets were written down, and
 * a tuple made from a short binary or a short block may keep fewer than
 * three. The shown length is never below three, so a tuple of one octet
 * still reads and molds as three.
 *
 * <p>The octets past the kept length are zeros rather than absent, which
 * is what makes {@code 1.2.3} equal to {@code 1.2.3.0}. The two are equal
 * and are not the same tuple, because only the length tells them apart.
 * That is the whole of the difference between {@code =} and {@code ==}
 * here, and it is why the length is kept rather than being padded away on
 * the way in.
 *
 * <p>This is {@code REBTUP} in {@code sys-value.h}: a length byte and
 * twelve octets. {@code Emit_Tuple} in {@code t-tuple.c} is the padding to
 * three, and {@code Cmp_Tuple} beside it is the comparison over the zeros.
 */
public record TupleValue(int[] segments) implements Value, PathTarget {

    /** What a tuple shows however few octets it keeps. */
    public static final int MINIMUM_SHOWN_SEGMENTS = 3;

    public static final int MAXIMUM_SEGMENTS = 12;

    private static final int HEX_DIGITS_SEGMENT = 2;

    @Override
    public String writeInHex(HexWidth width) {
        StringBuilder hex = new StringBuilder();
        for (int segment : segments) {
            hex.append(String.format("%02X", segment));
        }
        for (int padded = segments.length; padded < MINIMUM_SHOWN_SEGMENTS; padded++) {
            hex.append("00");
        }
        return width.keepFromLeft(hex.toString(), HEX_DIGITS_SEGMENT * segments.length);
    }

    public TupleValue {
        if (segments == null) {
            throw new IllegalArgumentException("a tuple must have segments");
        }
        if (segments.length > MAXIMUM_SEGMENTS) {
            throw new IllegalArgumentException(
                    "a tuple keeps at most " + MAXIMUM_SEGMENTS
                            + " segments, got " + segments.length);
        }
        for (int segment : segments) {
            if (segment < 0 || segment > 255) {
                throw new IllegalArgumentException(
                        "a tuple segment is an octet, got " + segment);
            }
        }
        segments = segments.clone();
    }

    public static TupleValue of(int... segments) {
        return new TupleValue(segments);
    }

    @Override
    public Value calculate(Value right, ArithmeticOperation operation) {
        return new TupleActions().combineWith(this, right, operation);
    }

    @Override
    public Value holdBetween(Value lowest, Value highest) {
        TupleValue floor = (TupleValue) lowest;
        TupleValue ceiling = (TupleValue) highest;
        int[] held = new int[segments.length];
        for (int at = 0; at < held.length; at++) {
            held[at] = Math.max(floor.readOctetAt(at + 1),
                    Math.min(ceiling.readOctetAt(at + 1), segments[at]));
        }
        return TupleValue.of(held);
    }

    @Override
    public Value partWayTo(Value destination, double fraction) {
        if (!(destination instanceof TupleValue reached)) {
            throw Raised.of(EvaluationFailure.TYPE_MISMATCH, this, destination);
        }
        int width = Math.max(segmentCount(), reached.segmentCount());
        int[] octets = new int[width];
        for (int at = 1; at <= width; at++) {
            int from = readOctetAt(at);
            octets[at - 1] = (int) (from + (reached.readOctetAt(at) - from) * fraction);
        }
        return TupleValue.of(octets);
    }


    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        return switch (right) {
            case TupleValue theirs -> combineOctetByOctetAgainst(theirs, operation);
            case IntegerValue(long magnitude) -> combineEveryOctetAgainst(magnitude, operation);
            default -> throw Raised.notRelatedToAction(this, operation.actionName());
        };
    }

    private Value combineEveryOctetAgainst(long magnitude, BitwiseOperation operation) {
        int[] combined = new int[segments.length];
        for (int at = 0; at < combined.length; at++) {
            combined[at] = clampToOctet(
                    operation.onWholeElements(segments[at], magnitude));
        }
        return TupleValue.of(combined);
    }

    private Value combineOctetByOctetAgainst(TupleValue theirs, BitwiseOperation operation) {
        int[] yours = theirs.segments;
        int[] combined = new int[Math.max(segments.length, yours.length)];
        for (int at = 0; at < combined.length; at++) {
            long mine = at < segments.length ? segments[at] : 0;
            long theirsHere = at < yours.length ? yours[at] : 0;
            combined[at] = clampToOctet(
                    operation.onWholeElements(mine, theirsHere));
        }
        return TupleValue.of(combined);
    }

    private int clampToOctet(long combined) {
        return (int) Math.clamp(combined, 0L, 255L);
    }

    /** How many octets were written down, which may be fewer than three. */
    public int segmentCount() {
        return segments.length;
    }

    /** How many octets a tuple shows, which is never fewer than three. */
    public int shownCount() {
        return Math.max(segments.length, MINIMUM_SHOWN_SEGMENTS);
    }

    public TupleValue reverseFront(int howMany) {
        int width = Integer.compareUnsigned(howMany, segmentCount()) < 0
                ? howMany
                : segmentCount();
        int[] octets = segments();
        for (int at = 0; at < width / 2; at++) {
            int held = octets[at];
            octets[at] = octets[width - at - 1];
            octets[width - at - 1] = held;
        }
        return TupleValue.of(octets);
    }

    @Override
    public Value pick(int oneBasedPosition) {
        return oneBasedPosition < 1 || oneBasedPosition > shownCount()
                ? NoneValue.none()
                : IntegerValue.of(readOctetAt(oneBasedPosition));
    }

    @Override
    public Value pickBy(Value selector) {
        if (!(selector instanceof IntegerValue || selector instanceof AnyDecimalValue)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, selector);
        }
        return Value.super.pickBy(selector);
    }

    @Override
    public Value stepIntoBy(Value selector) {
        if (!(selector instanceof IntegerValue(long at))) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, selector);
        }
        return at < 1 || at > shownCount() ? NoneValue.none() : pick((int) at);
    }

    @Override
    public void writeThrough(Slot place, Value selector, Value written) {
        if (!(selector instanceof IntegerValue(long magnitude))) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, selector);
        }
        place.setValue(withOctetWritten((int) magnitude, written));
    }

    private TupleValue withOctetWritten(int position, Value written) {
        if (position < 1 || position > MAXIMUM_SEGMENTS) {
            throw Raised.cannotSelect(IntegerValue.of(position));
        }
        if (written instanceof NoneValue) {
            return TupleValue.of(Arrays.copyOf(segments, position - 1));
        }
        long amount = switch (written) {
            case IntegerValue(long magnitude) -> magnitude;
            case AnyDecimalValue quantity -> (long) quantity.quantity();
            default -> throw Raised.of(EvaluationFailure.BAD_PATH_SET);
        };
        int[] octets = padOctetsToTwelve();
        octets[position - 1] = (int) Math.max(0, Math.min(TupleDatatype.LARGEST_OCTET, amount));
        int kept = position > shownCount() ? position : segmentCount();
        return TupleValue.of(Arrays.copyOf(octets, kept));
    }

    /** An octet by position, counting from one, and zero past the kept ones. */
    public int readOctetAt(int oneBasedPosition) {
        return oneBasedPosition >= 1 && oneBasedPosition <= segments.length
                ? segments[oneBasedPosition - 1]
                : 0;
    }

    /** The octets a comparison sees: what was written, then zeros. */
    public int[] padOctetsToTwelve() {
        int[] all = new int[MAXIMUM_SEGMENTS];
        System.arraycopy(segments, 0, all, 0, segments.length);
        return all;
    }

    @Override
    public int[] segments() {
        return segments.clone();
    }

    private static final int OCTET_MASK = 0xFF;

    @Override
    public Value randomise(RandomDraw draw) {
        int[] octets = segments();
        for (int at = 0; at < octets.length; at++) {
            if (octets[at] != 0) {
                octets[at] = draw.belowWithoutNarrowing(octets[at] + 1) & OCTET_MASK;
            }
        }
        return TupleValue.of(octets);
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        return octetChecksum.applyAsLong(listShownOctets());
    }

    private byte[] listShownOctets() {
        byte[] octets = new byte[shownCount()];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = (byte) readOctetAt(at + 1);
        }
        return octets;
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    public static final Datatype TYPE = new TupleDatatype();

    private static final class TupleDatatype extends ScalarDatatype {

        private static final int LARGEST_OCTET = 255;

        TupleDatatype() {
            super("tuple");
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            if (!contents.stream().allMatch(TupleDatatype::isSegment)) {
                throw refuseConstruction(contents);
            }
            return construction.make(this, BlockValue.of(contents));
        }

        private static boolean isSegment(Value written) {
            return written instanceof IntegerValue
                    || written instanceof CharacterValue
                    || written instanceof DecimalValue;
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return switch (from) {
                case TupleValue already -> already;
                case AnyStringValue text -> scanTupleFrom(text.text(), from);
                case AnyBlockValue segments -> tupleFromSegments(segments);
                case BinaryValue octets -> tupleFromOctets(octets);
                case IssueValue issue -> tupleFromHexPairs(issue.spelling(), from);
                default -> throw refuse(from);
            };
        }

        private Value tupleFromSegments(AnyBlockValue segments) {
            List<Value> items = segments.remaining();
            if (items.size() > MAXIMUM_SEGMENTS) {
                throw refuse(segments);
            }
            int[] octets = new int[items.size()];
            for (int at = 0; at < items.size(); at++) {
                octets[at] = octetFrom(items.get(at), segments);
            }
            return TupleValue.of(octets);
        }

        private int octetFrom(Value item, Value whole) {
            long number = switch (item) {
                case IntegerValue wholeNumber -> wholeNumber.magnitude();
                case CharacterValue letter -> letter.codepoint();
                case AnyDecimalValue fractional -> Math.round(Math.abs(fractional.quantity()))
                        * (fractional.quantity() < 0 ? -1 : 1);
                default -> throw refuse(whole);
            };
            if (number < 0 || number > LARGEST_OCTET) {
                throw refuse(whole);
            }
            return (int) number;
        }

        private Value tupleFromOctets(BinaryValue octets) {
            int width = Math.min(octets.lengthFromHere(), MAXIMUM_SEGMENTS);
            int[] kept = new int[width];
            for (int at = 0; at < width; at++) {
                kept[at] = octets.storage().at(octets.index() + at) & OCTET_MASK;
            }
            return TupleValue.of(kept);
        }

        private Value tupleFromHexPairs(String digits, Value original) {
            if (digits.length() % 2 != 0 || digits.length() / 2 > MAXIMUM_SEGMENTS) {
                throw refuse(original);
            }
            int[] octets = new int[digits.length() / 2];
            for (int at = 0; at < octets.length; at++) {
                try {
                    octets[at] = Integer.parseInt(digits.substring(at * 2, at * 2 + 2), 16);
                } catch (NumberFormatException notHexadecimal) {
                    throw refuse(original);
                }
            }
            return TupleValue.of(octets);
        }

        private Value scanTupleFrom(String text, Value original) {
            String token = new WrittenText(text)
                    .findOneToken(MAXIMUM_SEGMENTS * 4 + 1);
            String[] parts = token.split("\\.", -1);
            if (parts.length > MAXIMUM_SEGMENTS) {
                throw refuse(original);
            }
            int width = Math.max(parts.length, MINIMUM_SHOWN_SEGMENTS);
            int[] octets = new int[width];
            for (int at = 0; at < parts.length; at++) {
                if (parts[at].isEmpty() && at == parts.length - 1) {
                    break;
                }
                int written;
                try {
                    written = Integer.parseInt(parts[at].trim());
                } catch (NumberFormatException notNumber) {
                    throw refuse(original);
                }
                if (written < 0 || written > LARGEST_OCTET) {
                    throw refuse(original);
                }
                octets[at] = written;
            }
            return TupleValue.of(octets);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TupleValue tuple
                && Arrays.equals(padOctetsToTwelve(), tuple.padOctetsToTwelve());
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(padOctetsToTwelve());
    }

    @Override
    public String toString() {
        return IntStream.rangeClosed(1, shownCount())
                .mapToObj(position -> Integer.toString(readOctetAt(position)))
                .collect(Collectors.joining("."));
    }
}
