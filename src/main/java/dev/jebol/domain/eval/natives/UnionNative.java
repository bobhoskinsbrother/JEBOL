package dev.jebol.domain.eval.natives;

public class UnionNative extends SetOperationNative {

    @Override
    public String nativeName() {
        return "union";
    }
}
