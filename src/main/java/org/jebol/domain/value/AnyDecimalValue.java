package org.jebol.domain.value;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.ToLongFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public abstract sealed class AnyDecimalValue implements Value, RebolNumber, CopiesItsCell, Cloneable
        permits DecimalValue, PercentValue {

    private final double quantity;

    private boolean lineMarked;

    @Override
    public Value copyCell(boolean marked) {
        try {
            AnyDecimalValue copy = (AnyDecimalValue) clone();
            copy.lineMarked = marked;
            return copy;
        } catch (CloneNotSupportedException unreachable) {
            throw new IllegalStateException(unreachable);
        }
    }

    @Override
    public boolean isLineMarked() {
        return lineMarked;
    }

    @Override
    public void markInPlace() {
        lineMarked = true;
    }

    AnyDecimalValue(double quantity) {
        this.quantity = quantity;
    }

    @Override
    public abstract Datatype datatype();

    abstract AnyDecimalValue makeSameKindHolding(double another);

    public double quantity() {
        return quantity;
    }

    @Override
    public Value randomise(RandomDraw draw) {
        return makeSameKindHolding(draw.fraction() * quantity);
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        return Double.doubleToRawLongBits(quantity);
    }

    @Override
    public Value makeAbsolute() {
        return quantity == 0.0 ? this : makeSameKindHolding(Math.abs(quantity));
    }

    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        throw Raised.notRelatedToAction(this, operation.actionName());
    }

    @Override
    public Value negated() {
        return makeSameKindHolding(-quantity);
    }

    @Override
    public Value holdBetween(Value lowest, Value highest) {
        return makeSameKindHolding(Math.max(((AnyDecimalValue) lowest).quantity,
                Math.min(((AnyDecimalValue) highest).quantity, quantity)));
    }

    @Override
    public Value combineWithNumber(Value right, ArithmeticOperation operation) {
        return operation.onFractions(quantity, Numbers.numberOrCharacterAsDouble(right), true);
    }

    @Override
    public boolean canDeductTime(ArithmeticOperation operation) {
        return false;
    }

    @Override
    public boolean canBeUsedToCalculateDate() {
        return false;
    }

    @Override
    public Optional<AnyDecimalValue> asDecimalNumber() {
        return Optional.of(this);
    }

    @Override
    public Optional<MoneyValue> asMoneyUsingCurrency(MoneyValue other) {
        return Optional.of(new MoneyValue(new Deci(quantity)));
    }

    @Override
    public Optional<Value[]> combineWith(Value other) {
        return switch (other) {
            case MoneyValue theirs -> pairUp(asMoneyUsingCurrency(theirs).orElseThrow(), theirs);
            case AnyDecimalValue ignored -> pairUp(this, other);
            case TimeValue theirs -> pairUp(this, theirs.asSeconds());
            default -> Optional.empty();
        };
    }

    @Override
    public Optional<Value> asDecimal(AnyDecimalDatatype wanted, Conversion asking) {
        return Optional.of(asItStands(wanted, quantity));
    }

    @Override
    public boolean isZero() {
        return quantity == 0.0;
    }

    public abstract static class AnyDecimalDatatype extends NumberDatatype {

        private static final int MOST_FRACTION_CHARACTERS = 24;

        private static final Pattern WRITTEN_DECIMAL = Pattern.compile(
                "[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)(?:[eE][+-]?[0-9]*)?");

        private static final Pattern WRITTEN_ENDLESS = Pattern.compile(
                "[+-]?[0-9']*[.,]?#(INF|NAN)", Pattern.CASE_INSENSITIVE);

        private static final Pattern EMPTY_EXPONENT = Pattern.compile("[eE][+-]?$");

        AnyDecimalDatatype(String spelling) {
            super(spelling);
        }

        public abstract AnyDecimalValue wrap(double quantity);

        public AnyDecimalValue wrapHundredths(double quantity) {
            return wrap(quantity);
        }

        abstract boolean isWrittenWithPercentSign();

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return from.asDecimal(this, asking).orElseGet(() -> scanIntoDecimal(from));
        }

        private Value scanIntoDecimal(Value from) {
            OptionalDouble scanned = scanQuantityFrom(from);
            if (scanned.isEmpty()) {
                throw refuse(from);
            }
            return from.countInHundredths(this, scanned.getAsDouble());
        }

        private OptionalDouble scanQuantityFrom(Value from) {
            if (from instanceof StringValue text) {
                return scanDecimalFrom(new WrittenText(text.text())
                        .findOneNumberIn(MOST_FRACTION_CHARACTERS));
            }
            if (from instanceof AnyBlockValue parts) {
                return OptionalDouble.of(multiplyMantissaByTenTo(parts));
            }
            return OptionalDouble.empty();
        }

        private double multiplyMantissaByTenTo(AnyBlockValue parts) {
            List<Value> both = parts.remaining();
            if (both.size() != 2) {
                throw refuse(parts);
            }
            double scaled = readNumberInBlock(both.get(0));
            double exponent = readNumberInBlock(both.get(1));
            while (exponent >= 1 && scaled != 0.0) {
                exponent--;
                scaled = refuseEndless(scaled * 10.0);
            }
            while (exponent <= -1 && scaled != 0.0 && !Double.isInfinite(scaled) && !Double.isNaN(scaled)) {
                exponent++;
                scaled /= 10.0;
            }
            return scaled;
        }

        private static double refuseEndless(double quantity) {
            if (Double.isInfinite(quantity) || Double.isNaN(quantity)) {
                throw Raised.of(EvaluationFailure.OVERFLOW);
            }
            return quantity;
        }

        private double readNumberInBlock(Value part) {
            return switch (part) {
                case IntegerValue(long magnitude) -> magnitude;
                case DecimalValue number -> number.quantity();
                default -> throw Raised.of(EvaluationFailure.BAD_MAKE_ARG,
                        DecimalValue.TYPE, part);
            };
        }

        private OptionalDouble scanDecimalFrom(String written) {
            if (written.indexOf('#') >= 0) {
                return readEndlessNumberIn(written);
            }
            String body = written;
            if (body.endsWith("%")) {
                if (!isWrittenWithPercentSign()) {
                    return OptionalDouble.empty();
                }
                body = body.substring(0, body.length() - 1);
            }
            return rewriteNumberForJvm(body)
                    .map(plain -> OptionalDouble.of(refuseEndless(Double.parseDouble(plain))))
                    .orElseGet(OptionalDouble::empty);
        }

        private Optional<String> rewriteNumberForJvm(String written) {
            String body = written.replace("'", "").replaceFirst(",", ".");
            return WRITTEN_DECIMAL.matcher(body).matches()
                    ? Optional.of(EMPTY_EXPONENT.matcher(body).replaceFirst(""))
                    : Optional.empty();
        }

        private OptionalDouble readEndlessNumberIn(String written) {
            Matcher endless = WRITTEN_ENDLESS.matcher(written);
            if (!endless.matches()) {
                return OptionalDouble.empty();
            }
            if (endless.group(1).equalsIgnoreCase("NAN")) {
                return OptionalDouble.of(Double.NaN);
            }
            return OptionalDouble.of(written.charAt(0) == '-'
                    ? Double.NEGATIVE_INFINITY
                    : Double.POSITIVE_INFINITY);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AnyDecimalValue number
                && number.datatype() == datatype()
                && Double.compare(number.quantity, quantity) == 0;
    }

    @Override
    public int hashCode() {
        return datatype().hashCode() * 31 + Double.hashCode(quantity);
    }

    @Override
    public String toString() {
        return Double.toString(quantity);
    }
}
