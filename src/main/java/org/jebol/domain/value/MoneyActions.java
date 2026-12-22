package org.jebol.domain.value;

public final class MoneyActions {

    private static final double SECONDS_IN_NANOSECOND = 1e-9;

    private static final double SECONDS_IN_HOUR = 3600.0;

    private final MoneyValue amount;

    public MoneyActions(MoneyValue amount) {
        this.amount = amount;
    }

    public Value combineWith(Value other, ArithmeticOperation operation) {
        return new MoneyValue(operation.onAmounts(amount.asDeci(), widenToMeet(other, operation)));
    }

    Raised refuseBitwise(Value other, BitwiseOperation operation) {
        return other instanceof MoneyValue || other instanceof IntegerValue || other instanceof AnyDecimalValue
                ? Raised.cannotUseAction(amount, operation.actionName())
                : Raised.notRelatedToAction(amount, operation.actionName());
    }

    private Deci widenToMeet(Value other, ArithmeticOperation operation) {
        return switch (other) {
            case MoneyValue money -> money.asDeci();
            case IntegerValue(long magnitude) -> new Deci(magnitude);
            case AnyDecimalValue decimal -> new Deci(decimal.quantity());
            case TimeValue time when operation.multiplies() -> new HoursBilled(time).asDeci();
            default -> throw Raised.of(EvaluationFailure.NOT_RELATED,
                    SetWordValue.of(operation.spelling()), MoneyValue.TYPE);
        };
    }

    public record HoursBilled(TimeValue time) {

        public Deci asDeci() {
            return new Deci(time.nanoseconds() * SECONDS_IN_NANOSECOND / SECONDS_IN_HOUR);
        }
    }

    public Value holdBetween(MoneyValue lowest, MoneyValue highest) {
        if (amount.asDeci().isLesserOrEqualTo(lowest.asDeci())) {
            return lowest;
        }
        if (highest.asDeci().isLesserOrEqualTo(amount.asDeci())) {
            return highest;
        }
        return amount;
    }
}
