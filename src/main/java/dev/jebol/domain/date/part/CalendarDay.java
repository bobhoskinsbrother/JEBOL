package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.Value;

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
