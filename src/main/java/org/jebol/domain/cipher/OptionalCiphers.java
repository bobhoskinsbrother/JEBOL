package org.jebol.domain.cipher;

import java.util.List;

public interface OptionalCiphers {

    List<CarriedCipher> ciphers();

    Keystream keyRc4(byte[] key);
}
