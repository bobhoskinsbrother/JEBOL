package dev.jebol.domain.date.part;

import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Value;

final class Weekday implements DateField {

    @Override
    public Value readFrom(DateValue date) {
        return IntegerValue.of(date.asLocalDate().getDayOfWeek().getValue());
    }
}
