package dev.jebol.domain.date.part;

import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Int32;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.Value;

record Assigned(Value value, int wholeNumber, Value selector) {

    private static final double HALF_NANOSECOND = 5.0e-10;

    private static final int MINUTES_IN_QUARTER = 15;
    private static final int QUARTERS_IN_HOUR = 60 / MINUTES_IN_QUARTER;
    private static final int FURTHEST_ZONE_QUARTERS = 15 * QUARTERS_IN_HOUR;
    private static final long NANOSECONDS_IN_QUARTER =
            MINUTES_IN_QUARTER * 60 * TimeValue.NANOSECONDS_PER_SECOND;

    static Assigned to(DateField field, Value given, Value selector) {
        return switch (given) {
            case IntegerValue number -> new Assigned(number, readWholeNumber(field, number), selector);
            case DecimalValue number -> new Assigned(number, readWholeNumber(field, number), selector);
            case NoneValue none -> new Assigned(none, 0, selector);
            case Value other when field.takes(other) -> new Assigned(other, 0, selector);
            default -> throw refuse(given, selector);
        };
    }

    private static int readWholeNumber(DateField field, Value number) {
        return field.takesNegativeNumbers() ? Int32.read(number) : Int32.readAtLeast(0, number);
    }

    boolean isNothing() {
        return value instanceof NoneValue;
    }

    DateValue asDate() {
        if (value instanceof DateValue other) {
            return other;
        }
        throw refusal();
    }

    int asWrittenWholeNumber() {
        if (value instanceof IntegerValue) {
            return wholeNumber;
        }
        throw refusal();
    }

    double asDecimal() {
        if (value instanceof DecimalValue counted) {
            return counted.quantity();
        }
        throw refusal();
    }

    long asSecondsOnClock() {
        return value instanceof DecimalValue fraction
                ? (long) ((fraction.quantity() + HALF_NANOSECOND) * TimeValue.NANOSECONDS_PER_SECOND)
                : wholeNumber * TimeValue.NANOSECONDS_PER_SECOND;
    }

    long asSecondsWithinMinute() {
        return value instanceof DecimalValue fraction
                ? wholeNumber * TimeValue.NANOSECONDS_PER_SECOND
                        + (int) ((fraction.quantity() - wholeNumber) * TimeValue.NANOSECONDS_PER_SECOND)
                : wholeNumber * TimeValue.NANOSECONDS_PER_SECOND;
    }

    int asZoneInMinutes() {
        int quarters = value instanceof TimeValue(long nanoseconds)
                ? (int) (nanoseconds / NANOSECONDS_IN_QUARTER)
                : wholeNumber * QUARTERS_IN_HOUR;
        if (Math.abs((long) quarters) > FURTHEST_ZONE_QUARTERS) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE);
        }
        return quarters * MINUTES_IN_QUARTER;
    }

    Raised refusal() {
        return refuse(value, selector);
    }

    private static Raised refuse(Value given, Value selector) {
        return Raised.of(EvaluationFailure.BAD_FIELD_SET, selector, given.datatype());
    }
}
