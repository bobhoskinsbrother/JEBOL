package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.Value;

final class CalendarDay implements WritableDateField {

    @Override
    public boolean takes(Value given) {
        return given instanceof DateValue;
    }

    @Override
    public Value readFrom(DateValue date) {
        return date.asJustDay();
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        DateValue other = given.asDate();
        DateValue stored = other.asStoredInUtc();
        return date.withYear(stored.year()).withMonth(stored.month()).withDay(stored.day())
                .withZone(other.zoneMinutes().orElse(0));
    }
}
