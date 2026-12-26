package dev.jebol.domain.host;

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;
import java.util.Optional;

public final class JvmCharacterSets implements CharacterSetPort {

    private static final int UTF32_WIDTH = 4;

    private static final int REPLACEMENT_CHARACTER = 0xFFFD;

    @Override
    public boolean has(String name) {
        return find(name).isPresent();
    }

    @Override
    public String decode(byte[] octets, String name) {
        Charset charset = require(name);
        if (charset.name().equalsIgnoreCase("UTF-32BE")) {
            return decodeUtf32KeepingLeadingMark(octets, true);
        }
        if (charset.name().equalsIgnoreCase("UTF-32LE")) {
            return decodeUtf32KeepingLeadingMark(octets, false);
        }
        return new String(octets, charset);
    }

    @Override
    public byte[] encode(String text, String name) {
        return text.getBytes(require(name));
    }

    private static Charset require(String name) {
        return find(name).orElseThrow(() -> new IllegalArgumentException(name + " is not a character set this host has"));
    }

    private static Optional<Charset> find(String name) {
        try {
            return Optional.of(Charset.forName(name));
        } catch (IllegalCharsetNameException | UnsupportedCharsetException unknown) {
            return Optional.empty();
        }
    }

    private static String decodeUtf32KeepingLeadingMark(byte[] octets, boolean bigEndian) {
        StringBuilder text = new StringBuilder();
        for (int at = 0; at + UTF32_WIDTH <= octets.length; at += UTF32_WIDTH) {
            int point = 0;
            for (int each = 0; each < UTF32_WIDTH; each++) {
                int octet = octets[at + (bigEndian ? each : UTF32_WIDTH - 1 - each)] & 0xFF;
                point = (point << 8) | octet;
            }
            text.appendCodePoint(isCharacter(point) ? point : REPLACEMENT_CHARACTER);
        }
        if (octets.length % UTF32_WIDTH != 0) {
            text.appendCodePoint(REPLACEMENT_CHARACTER);
        }
        return text.toString();
    }

    private static boolean isCharacter(int point) {
        return Character.isValidCodePoint(point)
                && (point < Character.MIN_SURROGATE || point > Character.MAX_SURROGATE);
    }
}
