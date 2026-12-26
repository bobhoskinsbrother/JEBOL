package dev.jebol.domain.eval.actions;

import dev.jebol.domain.value.BitwiseOperation;
import dev.jebol.domain.value.Xor;

public class BitwiseXorAction extends BitwiseAction {

    @Override
    public String nativeName() {
        return "xor~";
    }

    @Override
    protected BitwiseOperation operation() {
        return new Xor();
    }
}
