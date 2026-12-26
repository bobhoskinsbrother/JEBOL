package dev.jebol.optional.bases;

import dev.jebol.domain.eval.OptionalBase;

public final class Base36 implements OptionalBase {

    private static final int BASE = 36;
    private static final String DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int BYTES_IN_NUMBER = 8;
    private static final int LONGEST_NUMBER = 13;

    @Override
    public int base() {
        return BASE;
    }

    @Override
    public String enbase(byte[] octets) {
        if (octets.length == 0) {
            return "";
        }
        if (octets.length > BYTES_IN_NUMBER) {
            throw new ArithmeticException("more bytes than a number can hold");
        }
        long number = 0;
        for (byte each : octets) {
            number = number << 8 | each & 0xFFL;
        }
        if (number == 0) {
            return "0";
        }
        StringBuilder digits = new StringBuilder();
        while (number != 0) {
            digits.append(DIGITS.charAt((int) Long.remainderUnsigned(number, BASE)));
            number = Long.divideUnsigned(number, BASE);
        }
        return digits.reverse().toString();
    }

    @Override
    public byte[] debase(String text) {
        String digits = removeWhitespace(text);
        if (digits.isEmpty()) {
            return new byte[0];
        }
        if (digits.length() > LONGEST_NUMBER) {
            throw new IllegalArgumentException("more than thirteen base 36 digits");
        }
        long number = 0;
        for (int at = 0; at < digits.length(); at++) {
            int digit = Character.digit(digits.charAt(at), BASE);
            if (digit < 0) {
                throw new IllegalArgumentException("not a base 36 digit");
            }
            number = number * BASE + digit;
        }
        byte[] eight = new byte[BYTES_IN_NUMBER];
        for (int at = BYTES_IN_NUMBER - 1; at >= 0; at--) {
            eight[at] = (byte) number;
            number >>>= 8;
        }
        return eight;
    }

    private String removeWhitespace(String text) {
        StringBuilder kept = new StringBuilder(text.length());
        for (int at = 0; at < text.length(); at++) {
            if (!Character.isWhitespace(text.charAt(at))) {
                kept.append(text.charAt(at));
            }
        }
        return kept.toString();
    }
}
