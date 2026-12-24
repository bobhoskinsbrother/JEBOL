package org.jebol.optional.bases;

import org.jebol.domain.eval.OptionalBase;
import org.jebol.domain.eval.compression.Octets;

public final class Base85 implements OptionalBase {

    private static final int BASE = 85;
    private static final int FIRST = '!';
    private static final int LAST = 'u';
    private static final char ZERO_GROUP = 'z';
    private static final int BYTES_IN_GROUP = 4;
    private static final int DIGITS_IN_GROUP = 5;

    @Override
    public int base() {
        return BASE;
    }

    @Override
    public String enbase(byte[] octets) {
        StringBuilder text = new StringBuilder(octets.length * DIGITS_IN_GROUP / BYTES_IN_GROUP + 2);
        for (int at = 0; at < octets.length; at += BYTES_IN_GROUP) {
            int held = Math.min(BYTES_IN_GROUP, octets.length - at);
            long group = 0;
            for (int step = 0; step < BYTES_IN_GROUP; step++) {
                group = group << 8 | (step < held ? octets[at + step] & 0xFFL : 0L);
            }
            if (held == BYTES_IN_GROUP && group == 0) {
                text.append(ZERO_GROUP);
                continue;
            }
            char[] five = new char[DIGITS_IN_GROUP];
            for (int digit = DIGITS_IN_GROUP - 1; digit >= 0; digit--) {
                five[digit] = (char) (FIRST + group % BASE);
                group /= BASE;
            }
            text.append(five, 0, held + 1);
        }
        return text.toString();
    }

    @Override
    public byte[] debase(String text) {
        Octets decoded = new Octets();
        long group = 0;
        int held = 0;
        boolean groupBegun = false;
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            if (letter == ZERO_GROUP && !groupBegun) {
                writeTopBytes(decoded, 0, BYTES_IN_GROUP);
                continue;
            }
            groupBegun = true;
            if (isSkipped(letter)) {
                continue;
            }
            if (letter < FIRST || letter > LAST) {
                throw new IllegalArgumentException("not an ascii85 character");
            }
            group = group * BASE + (letter - FIRST);
            if (++held == DIGITS_IN_GROUP) {
                writeTopBytes(decoded, group, BYTES_IN_GROUP);
                group = 0;
                held = 0;
                groupBegun = false;
            }
        }
        if (groupBegun) {
            group++;
            for (int padding = held; padding < DIGITS_IN_GROUP; padding++) {
                group = group * BASE;
            }
            writeTopBytes(decoded, group, held - 1);
        }
        return decoded.toArray();
    }

    private boolean isSkipped(char letter) {
        return letter == ' ' || letter == '\n' || letter == '\r' || letter == '\t';
    }

    private void writeTopBytes(Octets decoded, long group, int wanted) {
        if (group > 0xFFFFFFFFL) {
            throw new IllegalArgumentException("an ascii85 group above four bytes");
        }
        for (int step = 0; step < wanted; step++) {
            decoded.write((int) (group >>> (24 - step * 8)) & 0xFF);
        }
    }
}
