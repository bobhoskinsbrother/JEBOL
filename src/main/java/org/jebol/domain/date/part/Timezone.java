package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.Value;

final class Timezone implements WritableDateField {

    private static final long NANOSECONDS_IN_MINUTE = 60 * TimeValue.NANOSECONDS_PER_SECOND;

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
        int wanted = given.asZoneInMinutes();
        return date.withClock(date.clock().nanoseconds()
                        + (wanted - date.zoneMinutes()) * NANOSECONDS_IN_MINUTE)
                .withZone(wanted);
    }
}
