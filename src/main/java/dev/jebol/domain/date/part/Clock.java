package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.Value;

final class Clock implements WritableDateField {

    @Override
    public boolean needsClock() {
        return true;
    }

    @Override
    public boolean takes(Value given) {
        return given instanceof TimeValue || given instanceof DateValue;
    }

    @Override
    public Value readFrom(DateValue date) {
        return date.clock();
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return switch (given.value()) {
            case NoneValue none -> date.withNoClock().withZone(0);
            case TimeValue(long nanoseconds) -> date.withClock(nanoseconds);
            case DateValue other when other.timeOfDay().isEmpty() -> date.withNoClock();
            case DateValue other -> date.withClock(other.asStoredInUtc().nanosecondsOnClock());
            default -> date.withClock(given.asSecondsOnClock());
        };
    }
}
