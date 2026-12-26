package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Value;

final class Hour implements WritableDateField {

    @Override
    public boolean needsClock() {
        return true;
    }

    @Override
    public Value readFrom(DateValue date) {
        return IntegerValue.of(date.hourOnClock());
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return date.withClock(date.clock().withHour(given.wholeNumber()).nanoseconds());
    }
}
