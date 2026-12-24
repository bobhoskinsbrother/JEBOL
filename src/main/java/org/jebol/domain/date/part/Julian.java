package org.jebol.domain.date.part;

import org.jebol.domain.date.UnrolledDate;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.Value;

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
