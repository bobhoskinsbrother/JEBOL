package org.jebol.domain.read;

import java.util.OptionalInt;

public final class HeaderSearch {

    private static final String HEADER_WORD = "REBOL";

    private static final int END_OF_SOURCE = 0;

    private static final int NOWHERE = -1;

    private static final int MARK_LENGTH = 3;

    private final byte[] source;

    private final LexicalClasses lex = new LexicalClasses();

    public HeaderSearch(byte[] source) {
        this.source = source;
    }

    public OptionalInt findHeader() {
        if (startsWithMarkOfWiderText()) {
            return OptionalInt.empty();
        }
        return findHeaderFrom(startsWith(0xEF, 0xBB, 0xBF) ? MARK_LENGTH : 0);
    }

    private boolean startsWithMarkOfWiderText() {
        return startsWith(0xFE, 0xFF) || startsWith(0xFF, 0xFE) || startsWith(0, 0, 0xFE, 0xFF);
    }

    private boolean startsWith(int... octets) {
        if (source.length < octets.length) {
            return false;
        }
        for (int index = 0; index < octets.length; index++) {
            if (at(index) != octets[index]) {
                return false;
            }
        }
        return true;
    }

    private int at(int index) {
        return index < source.length ? source[index] & 0xFF : END_OF_SOURCE;
    }

    private OptionalInt findHeaderFrom(int first) {
        int word = NOWHERE;
        int bracketBefore = NOWHERE;
        int here = first;
        while (true) {
            while (lex.isSpace(at(here))) {
                here++;
            }
            int octet = at(here);
            if (octet == END_OF_SOURCE) {
                return OptionalInt.empty();
            }
            if (octet == '[' && word != NOWHERE) {
                return OptionalInt.of(bracketBefore != NOWHERE ? bracketBefore : word);
            }
            if (octet == '[') {
                bracketBefore = here++;
                continue;
            }
            if (isHeaderWordAt(here)) {
                word = here;
                here += HEADER_WORD.length();
                continue;
            }
            if (octet == 'r' || octet == 'R') {
                bracketBefore = NOWHERE;
            } else if (octet != ';' && !isLineEnd(octet)) {
                word = NOWHERE;
                bracketBefore = NOWHERE;
            }
            here = skipLine(here);
        }
    }

    private boolean isHeaderWordAt(int from) {
        for (int index = 0; index < HEADER_WORD.length(); index++) {
            if (Character.toUpperCase(at(from + index)) != HEADER_WORD.charAt(index)) {
                return false;
            }
        }
        return true;
    }

    private int skipLine(int from) {
        int here = from;
        while (at(here) != END_OF_SOURCE && !isLineEnd(at(here))) {
            here++;
        }
        if (at(here) == '\r' && at(here + 1) == '\n') {
            here++;
        }
        return at(here) == END_OF_SOURCE ? here : here + 1;
    }

    private static boolean isLineEnd(int octet) {
        return octet == '\r' || octet == '\n';
    }
}
