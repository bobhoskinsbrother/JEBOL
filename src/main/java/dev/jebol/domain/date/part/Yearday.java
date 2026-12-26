package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Value;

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
