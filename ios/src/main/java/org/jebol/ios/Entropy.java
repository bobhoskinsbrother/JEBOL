package org.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

public final class Entropy {

    private Entropy() {
    }

    public static void fill(byte[] bytes) {
        if (bytes.length > 0) {
            arc4random_buf(Address.ofData(bytes), bytes.length);
        }
    }

    @Import(name = "arc4random_buf")
    @Include(value = "stdlib.h", isSystem = true)
    private static native void arc4random_buf(Address buffer, int length);
}
