package dev.jebol.domain.value;

import java.util.List;
import java.util.Optional;
import java.util.function.ToLongFunction;

/**
 * A single Unicode scalar value.
 *
 * <p>A codepoint rather than a Java {@code char}, because a {@code char} is a
 * UTF-16 code unit and half of an astral character is not a character.
 */
public record CharacterValue(int codepoint) implements Value {

    private static final int FIRST_SURROGATE = 0xD800;
    private static final int LAST_SURROGATE = 0xDFFF;

    @Override
    public Value randomise(RandomDraw draw) {
        return codepoint == 0 ? this : CharacterValue.of(drawValidCodepoint(draw));
    }

    private int drawValidCodepoint(RandomDraw draw) {
        while (true) {
            int picked = 1 + draw.below(codepoint);
            if (isCharacter(picked)) {
                return picked;
            }
        }
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        return codepoint;
    }

    @Override
    public Value makeAbsolute() {
        return this;
    }

    @Override
    public String writeInHex(HexWidth width) {
        return width.keepSixteenDigitsToRight(codepoint, digitsItsMagnitudeNeeds());
    }

    private int digitsItsMagnitudeNeeds() {
        return codepoint <= 0xFF ? 2
                : codepoint <= 0xFFFF ? 4
                : codepoint <= 0xFFFFFF ? 6
                : 8;
    }


    @Override
    public Value calculate(Value right, ArithmeticOperation operation) {
        return new CharacterActions(this).combineWith(right, operation);
    }


    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        if (how.theyWereBroughtTogetherFirst()) {
            return UnicodeCases.TABLES.areAlike(codepoint, codepointFrom(other));
        }
        return other instanceof CharacterValue(int theirs)
                && UnicodeCases.TABLES.haveSameCapital(codepoint, theirs);
    }

    private static int codepointFrom(Value value) {
        return value instanceof CharacterValue(int theirs)
                ? theirs
                : (int) ((IntegerValue) value).magnitude();
    }

    @Override
    public Optional<IntegerValue> asWholeNumber() {
        return Optional.of(IntegerValue.of(codepoint));
    }

    @Override
    public Optional<Value[]> combineWith(Value other) {
        return other instanceof IntegerValue
                ? pairUp(asWholeNumber().orElseThrow(), other)
                : Optional.empty();
    }

    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        return new CharacterActions(this)
                .combineBitwise(readWholeNumberFrom(right, operation), operation);
    }

    private long readWholeNumberFrom(Value right, BitwiseOperation operation) {
        return switch (right) {
            case CharacterValue(int other) -> other;
            case IntegerValue(long magnitude) -> magnitude;
            default -> throw Raised.notRelatedToAction(this, operation.actionName());
        };
    }


    public static final int MAXIMUM_CODEPOINT = 0x10FFFF;

    public static boolean isCharacter(long number) {
        boolean surrogate = number >= FIRST_SURROGATE && number <= LAST_SURROGATE;
        return number >= 0 && number <= MAXIMUM_CODEPOINT && !surrogate;
    }

    public CharacterValue {
        if (codepoint < 0 || codepoint > MAXIMUM_CODEPOINT) {
            throw new IllegalArgumentException(
                    "codepoint out of range: " + codepoint);
        }
        if (Character.isSurrogate((char) codepoint) && codepoint <= Character.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "a lone surrogate is not a character: " + codepoint);
        }
    }

    public static CharacterValue of(int codepoint) {
        return new CharacterValue(codepoint);
    }

    @Override
    public Optional<Value> asDecimal(AnyDecimalValue.AnyDecimalDatatype wanted, Conversion asking) {
        return Optional.of(asItStands(wanted, codepoint));
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    public static final Datatype TYPE = new CharacterDatatype();

    private static final class CharacterDatatype extends ScalarDatatype {

        private static final int MOST_HEX_DIGITS_SCANNED = 16;

        private static final int LAST_OCTET_READ_AS_ITSELF = 0x80;

        private static final int OCTETS_IN_SURROGATE = 3;

        private static final int NOT_A_SEQUENCE = -1;

        private static final int[] SMALLEST_BY_CONTINUATIONS = {0, 0x80, 0x800, 0x10000};

        CharacterDatatype() {
            super("char");
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            throw refuseConstruction(contents);
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return switch (from) {
                case CharacterValue already -> already;
                case StringValue text when text.text().isEmpty() -> throw refuse(from);
                case StringValue text -> CharacterValue.of(text.text().codePointAt(0));
                case BinaryValue octets -> decodeLeadingCharacter(octets);
                case IssueValue issue -> decodeHexIssue(issue);
                case IntegerValue whole -> makeCharacterAt(whole.magnitude(), from);
                case DecimalValue number when Double.isNaN(number.quantity()) ->
                        makeCharacterAt(Integer.MIN_VALUE, from);
                case DecimalValue number -> makeCharacterAt((long) number.quantity(), from);
                default -> throw refuse(from);
            };
        }

        private Value makeCharacterAt(long asked, Value given) {
            if (asked < Integer.MIN_VALUE || asked > Integer.MAX_VALUE) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, given);
            }
            if (!isCharacter(asked)) {
                throw Raised.of(EvaluationFailure.INVALID_CHAR,
                        IntegerValue.of(Integer.toUnsignedLong((int) asked)));
            }
            return CharacterValue.of((int) asked);
        }

        private boolean isALoneSurrogate(long asked) {
            return asked <= Character.MAX_VALUE && Character.isSurrogate((char) asked);
        }

        private Value decodeLeadingCharacter(BinaryValue octets) {
            byte[] bytes = octets.readBytesFromHere();
            if (bytes.length > 0 && (bytes[0] & 0xFF) <= LAST_OCTET_READ_AS_ITSELF) {
                return CharacterValue.of(bytes[0] & 0xFF);
            }
            int decoded = decodeSequenceAt(0, bytes);
            if (isALoneSurrogate(decoded)) {
                decoded = joinSurrogates(decoded, decodeSequenceAt(OCTETS_IN_SURROGATE, bytes));
            }
            if (decoded == NOT_A_SEQUENCE) {
                throw refuse(octets);
            }
            return CharacterValue.of(decoded);
        }

        private int joinSurrogates(int leading, int trailing) {
            boolean isPair = trailing != NOT_A_SEQUENCE
                    && Character.isHighSurrogate((char) leading) && Character.isLowSurrogate((char) trailing);
            return isPair ? Character.toCodePoint((char) leading, (char) trailing) : NOT_A_SEQUENCE;
        }

        private int decodeSequenceAt(int start, byte[] bytes) {
            if (start >= bytes.length) {
                return NOT_A_SEQUENCE;
            }
            int lead = bytes[start] & 0xFF;
            int continuations = countContinuationBytes(lead);
            if (continuations == 0 || bytes.length - start <= continuations) {
                return NOT_A_SEQUENCE;
            }
            int decoded = lead & (0x7F >> continuations);
            for (int at = start + 1; at <= start + continuations; at++) {
                int following = bytes[at] & 0xFF;
                if ((following & 0xC0) != 0x80) {
                    return NOT_A_SEQUENCE;
                }
                decoded = (decoded << 6) | (following & 0x3F);
            }
            boolean isInRange = decoded >= SMALLEST_BY_CONTINUATIONS[continuations]
                    && decoded <= Character.MAX_CODE_POINT;
            return isInRange ? decoded : NOT_A_SEQUENCE;
        }

        private int countContinuationBytes(int lead) {
            if ((lead & 0xE0) == 0xC0) {
                return 1;
            }
            if ((lead & 0xF0) == 0xE0) {
                return 2;
            }
            if ((lead & 0xF8) == 0xF0) {
                return 3;
            }
            return 0;
        }

        private Value decodeHexIssue(AnyWordValue issue) {
            String spelling = issue.spelling();
            if (spelling.isEmpty() || spelling.length() > MOST_HEX_DIGITS_SCANNED) {
                throw refuse(issue);
            }
            long decoded;
            try {
                decoded = Long.parseLong(spelling, 16);
            } catch (NumberFormatException notHexadecimal) {
                throw refuse(issue);
            }
            if (decoded < 0 || decoded > Character.MAX_CODE_POINT) {
                throw refuse(issue);
            }
            return CharacterValue.of((int) decoded);
        }
    }

    @Override
    public String toString() {
        return new String(Character.toChars(codepoint));
    }
}
