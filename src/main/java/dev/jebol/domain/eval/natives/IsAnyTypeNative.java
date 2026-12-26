package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.TypesetValue;

public class IsAnyTypeNative extends TypesetPredicateNative {

    @Override
    protected TypesetValue asked() {
        return TypesetValue.ANY_TYPE;
    }
}
