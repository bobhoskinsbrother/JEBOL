package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Value;

final class Yearday implements WritableDateField {

    @Override
    public boolean takesNegativeNumbers() {
        return true;
    }

    @Override
    public Value readFrom(DateValue date) {
        return IntegerValue.of(date.asLocalDate().getDayOfYear());
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return date.withDayOfYear(given.asWrittenWholeNumber());
    }
}
