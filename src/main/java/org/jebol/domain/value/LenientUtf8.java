package org.jebol.domain.value;

public final class LenientUtf8 {

    private static final int NOT_CHARACTER = 0xFFFF_FFFF;

    private static final int SURROGATE_PAIR_LENGTH = 6;

    private final byte[] octets;

    private int next;

    public LenientUtf8(byte[] octets) {
        this.octets = octets.clone();
    }

    public int terminalWidth() {
        int columns = 0;
        next = 0;
        while (next < octets.length) {
            columns += TerminalWidth.of(readCharacter());
        }
        return columns;
    }

    public static int lengthPromisedBy(int lead) {
        if ((lead & 0xE0) == 0xC0) {
            return 2;
        }
        if ((lead & 0xF0) == 0xE0) {
            return 3;
        }
        return (lead & 0xF8) == 0xF0 ? 4 : 1;
    }

    private int readCharacter() {
        int lead = octetAt(next);
        next++;
        if (lead < 0x80) {
            return lead;
        }
        if (lead < 0xC2 || lead > 0xF4) {
            return NOT_CHARACTER;
        }
        int length = lengthPromisedBy(lead);
        int character = lead & (0x7F >> length);
        for (int within = 1; within < length; within++) {
            if (next >= octets.length) {
                return NOT_CHARACTER;
            }
            int following = octetAt(next);
            if (!isContinuation(lead, within, following)) {
                return readSurrogatePairOrSkip();
            }
            next++;
            character = character << 6 | following & 0x3F;
        }
        return character;
    }

    private int readSurrogatePairOrSkip() {
        int first = next - 1;
        next++;
        if (first + SURROGATE_PAIR_LENGTH > octets.length) {
            return NOT_CHARACTER;
        }
        int high = readThreeOctets(first);
        int low = readThreeOctets(first + SURROGATE_PAIR_LENGTH / 2);
        if (high < 0xD800 || high > 0xDBFF || low < 0xDC00 || low > 0xDFFF) {
            return NOT_CHARACTER;
        }
        next = first + SURROGATE_PAIR_LENGTH;
        return Character.toCodePoint((char) high, (char) low);
    }

    private int readThreeOctets(int at) {
        return (octetAt(at) & 0x0F) << 12 | (octetAt(at + 1) & 0x3F) << 6 | octetAt(at + 2) & 0x3F;
    }

    private static boolean isContinuation(int lead, int within, int following) {
        if (within > 1) {
            return following >= 0x80 && following <= 0xBF;
        }
        int least = switch (lead) {
            case 0xE0 -> 0xA0;
            case 0xF0 -> 0x90;
            default -> 0x80;
        };
        int greatest = switch (lead) {
            case 0xED -> 0x9F;
            case 0xF4 -> 0x8F;
            default -> 0xBF;
        };
        return following >= least && following <= greatest;
    }

    private int octetAt(int at) {
        return octets[at] & 0xFF;
    }
}
