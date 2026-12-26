package dev.jebol.domain.eval;

public interface OptionalBase {

    int base();

    String enbase(byte[] octets);

    byte[] debase(String text);
}
