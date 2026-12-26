package dev.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.util.TimeZone;

final class SystemZone {

    private static final int LONGEST_NAME = 256;

    private SystemZone() {
    }

    static void becomeDefault() {
        byte[] name = new byte[LONGEST_NAME];
        int length = jebol_zone_name(Address.ofData(name), name.length);
        if (length > 0) {
            TimeZone.setDefault(TimeZone.getTimeZone(new String(name, 0, length, StandardCharsets.UTF_8)));
        }
    }

    @Import(name = "jebol_zone_name")
    @Include("jebol_native.h")
    private static native int jebol_zone_name(Address out, int capacity);
}
