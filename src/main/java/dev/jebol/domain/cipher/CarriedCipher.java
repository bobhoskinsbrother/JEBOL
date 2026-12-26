package dev.jebol.domain.cipher;

import java.util.function.Function;

public record CarriedCipher(String name, Function<CipherWork, RunningCipher> preparing) {

    public RunningCipher prepareFor(CipherWork work) {
        return preparing.apply(work);
    }
}
