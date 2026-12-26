package dev.jebol.domain.eval.actions;

import dev.jebol.domain.value.BitwiseOperation;
import dev.jebol.domain.value.Or;

public class BitwiseOrAction extends BitwiseAction {

    @Override
    public String nativeName() {
        return "or~";
    }

    @Override
    protected BitwiseOperation operation() {
        return new Or();
    }
}
