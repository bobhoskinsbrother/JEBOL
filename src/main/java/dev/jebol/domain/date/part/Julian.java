package dev.jebol.domain.date.part;

import dev.jebol.domain.date.UnrolledDate;
import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.Value;

final class Julian implements WritableDateField {

    @Override
    public Value readFrom(DateValue date) {
        return DecimalValue.of(JulianDay.countFromNoon(date));
    }

    @Override
    public UnrolledDate writeOn(UnrolledDate date, Assigned given) {
        return JulianDay.findDate(given.asDecimal());
    }
}
