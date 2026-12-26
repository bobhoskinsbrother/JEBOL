package dev.jebol.domain.eval.natives;

import dev.jebol.domain.value.TypesetValue;

public class IsInternalNative extends TypesetPredicateNative {

    @Override
    protected TypesetValue asked() {
        return TypesetValue.INTERNAL;
    }
}
