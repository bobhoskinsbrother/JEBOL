package org.jebol.domain.value;

public final class Int32 {

    private static final int WHAT_TRUE_COUNTS = 1;
    private static final int WHAT_FALSE_COUNTS = 2;

    private Int32() {
    }

    public static int read(Value given) {
        return switch (given) {
            case IntegerValue(long whole) when whole == (int) whole -> (int) whole;
            case DecimalValue number when isWithinRange(number.quantity()) -> (int) number.quantity();
            default -> throw Raised.of(EvaluationFailure.OUT_OF_RANGE, given);
        };
    }

    public static int readAtLeast(int least, Value given) {
        int read = read(given);
        if (read < least) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, given);
        }
        return read;
    }

    public static int readPosition(Value given) {
        return switch (given) {
            case LogicValue truth -> truth.isTruthy() ? WHAT_TRUE_COUNTS : WHAT_FALSE_COUNTS;
            case PercentValue share when isWithinRange(share.quantity()) -> (int) share.quantity();
            case IntegerValue ignored -> read(given);
            case AnyDecimalValue ignored -> read(given);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        };
    }

    private static boolean isWithinRange(double quantity) {
        return quantity >= Integer.MIN_VALUE && quantity <= Integer.MAX_VALUE;
    }
}
