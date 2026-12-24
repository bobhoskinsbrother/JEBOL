package org.jebol.domain.date.part;

import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.Value;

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
