package org.jebol.application;

public final class HexBytes {

    private HexBytes() {
    }

    public static String lower(byte[] bytes) {
        return write(bytes, "0123456789abcdef");
    }

    public static String upper(byte[] bytes) {
        return write(bytes, "0123456789ABCDEF");
    }

    private static String write(byte[] bytes, String digits) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(digits.charAt((value & 255) >>> 4));
            text.append(digits.charAt(value & 15));
        }
        return text.toString();
    }

    public static byte[] parse(String text) {
        if (text.length() % 2 != 0) {
            throw new IllegalArgumentException("Expected a pair of hex digits for each byte");
        }
        byte[] bytes = new byte[text.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (digit(text.charAt(2 * i)) * 16 + digit(text.charAt(2 * i + 1)));
        }
        return bytes;
    }

    private static int digit(char letter) {
        int value = Character.digit(letter, 16);
        if (value < 0 || letter > 127) {
            throw new IllegalArgumentException("Invalid hex digit " + letter);
        }
        return value;
    }
}
