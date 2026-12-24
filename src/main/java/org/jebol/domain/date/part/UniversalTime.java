package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.Value;

final class UniversalTime implements WritableDateField {

    @Override
    public boolean takes(Value given) {
        return given instanceof DateValue;
    }

    @Override
    public Value readFrom(DateValue date) {
        return date.asStoredInUtc();
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return UnrolledDate.copyFrom(given.asDate().asStoredInUtc()).withZone(0);
    }
}
