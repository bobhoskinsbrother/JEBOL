package dev.jebol.domain.cipher;

@FunctionalInterface
public interface OneBlock {

    byte[] encipher(byte[] block);
}
