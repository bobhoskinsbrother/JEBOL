package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Value;

final class Year implements WritableDateField {

    @Override
    public Value readFrom(DateValue date) {
        return IntegerValue.of(date.year());
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return date.withYear(given.wholeNumber());
    }
}
