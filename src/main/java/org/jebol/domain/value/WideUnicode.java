package org.jebol.domain.value;

import java.util.Optional;

public final class WideUnicode {

    private static final int UTF16_WIDTH = 2;
    private static final int UTF32_WIDTH = 4;
    private static final int BITS_IN_OCTET = 8;
    private static final int BYTE_ORDER_MARK = 0xFEFF;

    private WideUnicode() {
    }

    public static Optional<String> decode(byte[] bytes, int from, int to, int width, boolean bigEndian) {
        if ((to - from) % width != 0) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder((to - from) / width);
        int at = from;
        if (width == UTF32_WIDTH && at < to && readUnit(bytes, at, width, bigEndian) == BYTE_ORDER_MARK) {
            at += width;
        }
        while (at < to) {
            int unit = readUnit(bytes, at, width, bigEndian);
            at += width;
            if (width == UTF32_WIDTH) {
                if (!Character.isValidCodePoint(unit)) {
                    return Optional.empty();
                }
                text.appendCodePoint(unit);
            } else if (Character.isHighSurrogate((char) unit)) {
                if (at >= to) {
                    return Optional.empty();
                }
                int low = readUnit(bytes, at, UTF16_WIDTH, bigEndian);
                if (!Character.isLowSurrogate((char) low)) {
                    return Optional.empty();
                }
                text.append((char) unit).append((char) low);
                at += UTF16_WIDTH;
            } else if (Character.isLowSurrogate((char) unit)) {
                return Optional.empty();
            } else {
                text.append((char) unit);
            }
        }
        return Optional.of(text.toString());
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
