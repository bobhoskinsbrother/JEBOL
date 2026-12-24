package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Value;

final class Minute implements WritableDateField {

    @Override
    public boolean needsClock() {
        return true;
    }

    @Override
    public Value readFrom(DateValue date) {
        return IntegerValue.of(date.minuteOnClock());
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return date.withClock(date.clock().withMinute(given.wholeNumber()).nanoseconds());
    }
}
