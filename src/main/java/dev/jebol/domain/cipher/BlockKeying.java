package dev.jebol.domain.cipher;

@FunctionalInterface
public interface BlockKeying {

    OneBlock keyWith(byte[] key, boolean deciphering);
}
