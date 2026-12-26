package dev.jebol.domain.eval.actions;

import dev.jebol.domain.value.And;
import dev.jebol.domain.value.BitwiseOperation;

public class BitwiseAndAction extends BitwiseAction {

    @Override
    public String nativeName() {
        return "and~";
    }

    @Override
    protected BitwiseOperation operation() {
        return new And();
    }
}
