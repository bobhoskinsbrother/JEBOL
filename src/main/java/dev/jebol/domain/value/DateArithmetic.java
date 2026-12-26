package dev.jebol.domain.value;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;

public final class DateArithmetic {

    private static final double FIRST_BEYOND_CLOCK = 0x1p63;

    private final DateValue moment;

    public DateArithmetic(DateValue moment) {
        this.moment = moment;
    }

    public Value combineWith(Value right, ArithmeticOperation operation) {
        if (right instanceof DateValue to) {
            return countDaysSince(to, operation);
        }
        return moveBy(right, operation);
    }

    public Value takeFrom(Value left, ArithmeticOperation operation) {
        if (operation.canSubtractOneFromOther()) {
            throw Raised.notRelatedToAction(left, operation.spelling());
        }
        return moveBy(left, operation);
    }

    private Value countDaysSince(DateValue to, ArithmeticOperation operation) {
        if (!operation.canSubtractOneFromOther()) {
            throw Raised.cannotUseAction(moment, operation.spelling());
        }
        return IntegerValue.of(moment.dayNumber() - to.dayNumber());
    }

    private Value moveBy(Value span, ArithmeticOperation operation) {
        int days = span instanceof IntegerValue whole ? Int32.read(whole) : 0;
        refuseSpanDateCannotMoveBy(span, operation);
        int sign = operation.signWhenMoving();
        return span instanceof IntegerValue
                ? moveByDays((long) sign * days)
                : moveByClock(sign * clockShiftNanoseconds(span));
    }

    private void refuseSpanDateCannotMoveBy(Value span, ArithmeticOperation operation) {
        boolean movesDate = operation.isCommutative()
                ? !operation.multiplies()
                : operation.canSubtractOneFromOther();
        if (!movesDate
                || !(span instanceof IntegerValue
                        || span instanceof DecimalValue
                        || span instanceof TimeValue)) {
            throw Raised.cannotUseAction(moment, operation.spelling());
        }
    }

    private DateValue moveByDays(long days) {
        try {
            LocalDate shifted = LocalDate.ofEpochDay(
                    Math.addExact(moment.dayNumber(), days));
            requireSupportedYear(shifted);
            return new DateValue(shifted.getYear(), shifted.getMonthValue(),
                    shifted.getDayOfMonth(), moment.timeOfDay(), moment.zoneMinutes());
        } catch (ArithmeticException | DateTimeException outsideSupportedYears) {
            throw typeLimit();
        }
    }

    private DateValue moveByClock(long nanoseconds) {
        try {
            long shifted = Math.addExact(
                    moment.timeOfDay().map(TimeValue::nanoseconds).orElse(0L), nanoseconds);
            LocalDate day = LocalDate.ofEpochDay(Math.addExact(moment.dayNumber(),
                    Math.floorDiv(shifted, TimeValue.NANOSECONDS_PER_DAY)));
            requireSupportedYear(day);
            return new DateValue(day.getYear(), day.getMonthValue(), day.getDayOfMonth(),
                    Optional.of(TimeValue.ofNanoseconds(
                            Math.floorMod(shifted, TimeValue.NANOSECONDS_PER_DAY))),
                    moment.zoneMinutes());
        } catch (ArithmeticException | DateTimeException outsideSupportedYears) {
            throw typeLimit();
        }
    }

    private static void requireSupportedYear(LocalDate day) {
        if (day.getYear() < DateValue.EARLIEST_YEAR
                || day.getYear() > DateValue.LATEST_YEAR) {
            throw typeLimit();
        }
    }

    private static Raised typeLimit() {
        return Raised.of(EvaluationFailure.TYPE_LIMIT, DateValue.TYPE);
    }

    private static long clockShiftNanoseconds(Value span) {
        if (span instanceof TimeValue(long nanoseconds)) {
            return nanoseconds;
        }
        double shift = ((AnyDecimalValue) span).quantity() * TimeValue.NANOSECONDS_PER_DAY;
        if (!(Math.abs(shift) < FIRST_BEYOND_CLOCK)) {
            throw typeLimit();
        }
        return (long) shift;
    }

}
