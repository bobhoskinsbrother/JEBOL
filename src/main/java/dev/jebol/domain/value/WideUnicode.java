package dev.jebol.domain.value;

import java.util.Optional;

public final class WideUnicode {

    private static final int UTF32_WIDTH = 4;
    private static final int BITS_IN_OCTET = 8;
    private static final int BYTE_ORDER_MARK = 0xFEFF;

    private WideUnicode() {
    }

    public static Optional<String> decode(byte[] bytes, int from, int to, int width, boolean bigEndian) {
        if (findInvalidUnit(bytes, from, to, width, bigEndian) < to) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder((to - from) / width);
        for (int at = skipMark(bytes, from, to, width, bigEndian); at < to; at += width) {
            int unit = readUnit(bytes, at, width, bigEndian);
            if (width == UTF32_WIDTH) {
                text.appendCodePoint(unit);
            } else {
                text.append((char) unit);
            }
        }
        return Optional.of(text.toString());
    }

    public static int findInvalidUnit(byte[] bytes, int from, int to, int width, boolean bigEndian) {
        int at = skipMark(bytes, from, to, width, bigEndian);
        while (at + width <= to) {
            int unit = readUnit(bytes, at, width, bigEndian);
            if (width == UTF32_WIDTH) {
                if (!Character.isValidCodePoint(unit) || isSurrogate(unit)) {
                    return at;
                }
            } else if (Character.isHighSurrogate((char) unit)) {
                if (at + 2 * width > to
                        || !Character.isLowSurrogate((char) readUnit(bytes, at + width, width, bigEndian))) {
                    return at;
                }
                at += width;
            } else if (Character.isLowSurrogate((char) unit)) {
                return at;
            }
            at += width;
        }
        return at;
    }

    private static boolean isSurrogate(int codepoint) {
        return codepoint >= Character.MIN_SURROGATE && codepoint <= Character.MAX_SURROGATE;
    }

    private static int skipMark(byte[] bytes, int from, int to, int width, boolean bigEndian) {
        return width == UTF32_WIDTH && from + width <= to
                && readUnit(bytes, from, width, bigEndian) == BYTE_ORDER_MARK
                ? from + width
                : from;
    }

    private static int readUnit(byte[] bytes, int at, int width, boolean bigEndian) {
        int unit = 0;
        for (int octet = 0; octet < width; octet++) {
            int from = bigEndian ? at + octet : at + width - 1 - octet;
            unit = unit << BITS_IN_OCTET | bytes[from] & 0xFF;
        }
        return unit;
    }
}
