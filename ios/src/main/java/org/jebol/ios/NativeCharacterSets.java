package org.jebol.ios;

import org.jebol.domain.host.CharacterSetPort;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class NativeCharacterSets implements CharacterSetPort {

    private static final String UTF8 = "UTF-8";
    private static final byte[] REPLACEMENT_CHARACTER = "�".getBytes(StandardCharsets.UTF_8);
    private static final byte[] QUESTION_MARK = "?".getBytes(StandardCharsets.UTF_8);
    private static final byte[] NO_REPLACEMENT = new byte[0];
    private static final int UNKNOWN_CHARACTER_SET = -1;
    private static final int OUTPUT_TOO_SMALL = -2;
    private static final int MOST_BYTES_PER_INPUT_BYTE = 4;
    private static final int ROOM_FOR_A_MARK = 16;

    @Override
    public boolean has(String name) {
        return jebol_iconv_has(Address.ofData(terminated(name))) == 1;
    }

    @Override
    public String decode(byte[] octets, String name) {
        return new String(convert(octets, name, UTF8, REPLACEMENT_CHARACTER, false), StandardCharsets.UTF_8);
    }

    @Override
    public byte[] encode(String text, String name) {
        byte[] replacement = convert(QUESTION_MARK, UTF8, name, NO_REPLACEMENT, true);
        return convert(text.getBytes(StandardCharsets.UTF_8), UTF8, name, replacement, true);
    }

    private static byte[] convert(byte[] octets, String from, String to, byte[] replacement, boolean fromUtf8) {
        byte[] input = octets.length == 0 ? new byte[1] : octets;
        byte[] replacing = replacement.length == 0 ? new byte[1] : replacement;
        int capacity = octets.length * MOST_BYTES_PER_INPUT_BYTE + ROOM_FOR_A_MARK;
        while (true) {
            byte[] output = new byte[capacity];
            int written = jebol_iconv(Address.ofData(terminated(to)), Address.ofData(terminated(from)),
                    Address.ofData(input), octets.length, Address.ofData(output), output.length,
                    Address.ofData(replacing), replacement.length, fromUtf8 ? 1 : 0);
            if (written == UNKNOWN_CHARACTER_SET) {
                throw new IllegalArgumentException(from + " to " + to + " is not a conversion this host has");
            }
            if (written != OUTPUT_TOO_SMALL) {
                return Arrays.copyOf(output, written);
            }
            capacity *= 2;
        }
    }

    private static byte[] terminated(String name) {
        return (name + "\0").getBytes(StandardCharsets.US_ASCII);
    }

    @Import(name = "jebol_iconv_has")
    @Include("jebol_native.h")
    private static native int jebol_iconv_has(Address name);

    @Import(name = "jebol_iconv")
    @Include("jebol_native.h")
    private static native int jebol_iconv(Address to, Address from, Address in, int inLength, Address out,
            int outCapacity, Address replacement, int replacementLength, int fromUtf8);
}
