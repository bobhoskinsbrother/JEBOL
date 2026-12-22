package org.jebol.domain.cipher;

@FunctionalInterface
public interface Keystream {

    int readNextOctet();
}
