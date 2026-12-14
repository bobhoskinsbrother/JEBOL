package org.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;

final class SystemName {

    private static final int LONGEST_NAME = 256;

    private SystemName() {
    }

    static String read() {
        byte[] name = new byte[LONGEST_NAME];
        int length = jebol_system_name(Address.ofData(name), name.length);
        return length < 0 ? "" : new String(name, 0, length, StandardCharsets.US_ASCII);
    }

    @Import(name = "jebol_system_name")
    @Include("jebol_native.h")
    private static native int jebol_system_name(Address out, int capacity);
}
