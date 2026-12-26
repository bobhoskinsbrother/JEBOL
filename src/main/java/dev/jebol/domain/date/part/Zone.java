package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.TimeValue;
import dev.jebol.domain.value.Value;

final class Zone implements WritableDateField {

    @Override
    public boolean needsClock() {
        return true;
    }

    @Override
    public boolean takesNegativeNumbers() {
        return true;
    }

    @Override
    public boolean takes(Value given) {
        return given instanceof TimeValue;
    }

    @Override
    public Value readFrom(DateValue date) {
        return date.zoneAsTime();
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return date.withClock(date.clock().nanoseconds()).withZone(given.asZoneInMinutes());
    }
}
