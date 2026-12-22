package org.jebol.domain.value;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.ToLongFunction;

public record IntegerValue(long magnitude) implements Value, RebolNumber {

    @Override
    public boolean isEqualTo(Value other, Sameness how) {
        return other instanceof MoneyValue amount && !how.theyWereBroughtTogetherFirst()
                ? amount.compareDigitsWith(magnitude) == 0
                : RebolNumber.super.isEqualTo(other, how);
    }

    @Override
    public Value randomise(RandomDraw draw) {
        return IntegerValue.of(draw.upTo(magnitude));
    }

    @Override
    public long asCountOfRepetitions() {
        return magnitude;
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        return magnitude;
    }

    private static final int ALL_SIXTEEN_HEX_DIGITS = 16;

    @Override
    public String writeInHex(HexWidth width) {
        return width.keepSixteenDigitsToRight(magnitude, ALL_SIXTEEN_HEX_DIGITS);
    }

    @Override
    public long asPosition() {
        return magnitude;
    }

    @Override
    public byte[] asOctets() {
        return ByteBuffer.allocate(Long.BYTES).putLong(magnitude).array();
    }

    public byte[] asFewOctetsAsHoldIt() {
        byte[] whole = asOctets();
        if (magnitude < 0) {
            return whole;
        }
        int from = 0;
        while (from < Long.BYTES - 1 && whole[from] == 0) {
            from++;
        }
        return Arrays.copyOfRange(whole, from, Long.BYTES);
    }

    @Override
    public Value makeAbsolute() {
        if (magnitude == Long.MIN_VALUE) {
            throw Raised.of(EvaluationFailure.OVERFLOW);
        }
        return IntegerValue.of(Math.abs(magnitude));
    }

    @Override
    public Value holdBetween(Value lowest, Value highest) {
        return IntegerValue.of(Math.max(((IntegerValue) lowest).magnitude,
                Math.min(((IntegerValue) highest).magnitude, magnitude)));
    }

    @Override
    public Value combineWithNumber(Value right, ArithmeticOperation operation) {
        return switch (right) {
            case IntegerValue(long theirs) -> operation.onWholeNumbers(magnitude, theirs);
            case CharacterValue(int codepoint) ->
                    operation.onWholeNumbers(magnitude, codepoint);
            default -> operation.onFractions(
                    magnitude, Numbers.numberOrCharacterAsDouble(right), true);
        };
    }

    @Override
    public boolean canDeductTime(ArithmeticOperation operation) {
        return operation.canSubtractOneFromOther();
    }

    @Override
    public boolean canBeUsedToCalculateDate() {
        return true;
    }

    @Override
    public Optional<IntegerValue> asWholeNumber() {
        return Optional.of(this);
    }

    @Override
    public Optional<AnyDecimalValue> asDecimalNumber() {
        return Optional.of(DecimalValue.of(magnitude));
    }

    @Override
    public Optional<MoneyValue> asMoneyUsingCurrency(MoneyValue other) {
        return Optional.of(new MoneyValue(new Deci(magnitude)));
    }

    @Override
    public Optional<Value[]> combineWith(Value other) {
        return switch (other) {
            case AnyDecimalValue ignored -> meetAsDecimals(other);
            case TimeValue ignored -> meetAsDecimals(other);
            case MoneyValue theirs -> pairUp(asMoneyUsingCurrency(theirs).orElseThrow(), theirs);
            case CharacterValue letter ->
                    pairUp(this, letter.asWholeNumber().orElseThrow());
            default -> Optional.empty();
        };
    }

    private Optional<Value[]> meetAsDecimals(Value other) {
        return pairUp(asDecimalNumber().orElseThrow(),
                other.asDecimalNumber().orElseThrow());
    }

    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        return IntegerValue.of(operation.onWholeElements(
                magnitude, readWholeNumber(right, operation)));
    }

    private long readWholeNumber(Value right, BitwiseOperation operation) {
        return switch (right) {
            case IntegerValue(long other) -> other;
            case CharacterValue(int codepoint) -> codepoint;
            default -> throw Raised.notRelatedToAction(this, operation.actionName());
        };
    }


    public static IntegerValue of(long magnitude) {
        return new IntegerValue(magnitude);
    }

    @Override
    public Optional<Value> asDecimal(AnyDecimalValue.AnyDecimalDatatype wanted, Conversion asking) {
        return Optional.of(asItStands(wanted, magnitude));
    }

    @Override
    public boolean isZero() {
        return magnitude == 0;
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    public static final Datatype TYPE = new IntegerDatatype();

    private static final class IntegerDatatype extends NumberDatatype {

        private static final int MOST_HEX_DIGITS = 16;

        private static final int MOST_WHOLE_NUMBER_CHARACTERS = 25;

        private static final double TOO_LARGE_FOR_WHOLE_NUMBER = 9.223372036854776E18;

        IntegerDatatype() {
            super("integer");
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            throw refuseConstruction(contents);
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return switch (from) {
                case IntegerValue whole -> whole;
                case LogicValue truth -> {
                    if (!asking.builds()) {
                        throw refuse(from);
                    }
                    yield IntegerValue.of(truth.truth() ? 1 : 0);
                }
                case IssueValue issue -> readHexNumberIn(issue);
                case AnyStringValue text -> readWholeNumberFromText(text);
                case CharacterValue character -> IntegerValue.of(character.codepoint());
                case BinaryValue bytes -> IntegerValue.of(bytes.trailingBits());
                case DateValue moment -> IntegerValue.of(moment.wholeSecondsSinceEpoch());
                case AnyDecimalValue number -> makeWholeNumberWithinRange(number.quantity());
                case MoneyValue amount -> IntegerValue.of(amount.asDeci().toLong());
                case TimeValue clock ->
                        IntegerValue.of(clock.nanoseconds() / TimeValue.NANOSECONDS_PER_SECOND);
                default -> throw refuse(from);
            };
        }

        private Value makeWholeNumberWithinRange(double quantity) {
            if (Double.isNaN(quantity)
                    || quantity < -TOO_LARGE_FOR_WHOLE_NUMBER
                    || quantity >= TOO_LARGE_FOR_WHOLE_NUMBER) {
                throw Raised.of(EvaluationFailure.OVERFLOW);
            }
            return IntegerValue.of((long) quantity);
        }

        private Value readHexNumberIn(AnyWordValue issue) {
            String digits = issue.spelling();
            if (digits.isEmpty() || digits.length() > MOST_HEX_DIGITS
                    || digits.charAt(0) == '+' || digits.charAt(0) == '-') {
                throw refuse(issue);
            }
            try {
                return IntegerValue.of(new BigInteger(digits, 16).longValue());
            } catch (NumberFormatException notHexAtAll) {
                throw refuse(issue);
            }
        }

        private Value readWholeNumberFromText(AnyStringValue text) {
            String withoutSeparators = new WrittenText(text.text())
                    .findOneNumberIn(MOST_WHOLE_NUMBER_CHARACTERS)
                    .replace("'", "");
            try {
                return IntegerValue.of(Long.parseLong(withoutSeparators));
            } catch (NumberFormatException notWholeNumber) {
                return truncateDecimal(withoutSeparators, text);
            }
        }

        private Value truncateDecimal(String candidate, AnyStringValue original) {
            if (candidate.indexOf('.') < 0) {
                throw refuse(original);
            }
            double asNumber;
            try {
                asNumber = Double.parseDouble(candidate);
            } catch (NumberFormatException notNumberEither) {
                throw refuse(original);
            }
            if (!(Math.abs(asNumber) < TOO_LARGE_FOR_WHOLE_NUMBER)) {
                throw refuse(original);
            }
            return IntegerValue.of((long) asNumber);
        }
    }

    @Override
    public String toString() {
        return Long.toString(magnitude);
    }
}
