package dev.jebol.domain.date.part;

import dev.jebol.domain.value.DateValue;
import dev.jebol.domain.value.Value;

interface DateField {

    Value readFrom(DateValue date);

    default boolean needsClock() {
        return false;
    }

    default boolean takesNegativeNumbers() {
        return false;
    }

    default boolean takes(Value given) {
        return false;
    }
}
