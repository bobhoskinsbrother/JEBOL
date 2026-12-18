package org.jebol.domain.eval.crypto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

record DerElement(int tag, byte[] source, int start, int contentStart, int end) {

    static final int BOOLEAN = 0x01;
    static final int INTEGER = 0x02;
    static final int BIT_STRING = 0x03;
    static final int OCTET_STRING = 0x04;
    static final int OBJECT_IDENTIFIER = 0x06;
    static final int UTC_TIME = 0x17;
    static final int GENERALIZED_TIME = 0x18;
    static final int SEQUENCE = 0x30;

    private static final int LONG_LENGTH = 0x80;
    private static final int MOST_LENGTH_OCTETS = 4;

    static final class NotDer extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotDer(String why) {
            super(why, null, false, false);
        }
    }

    static DerElement readWhole(byte[] encoded) {
        DerElement element = readAt(encoded, 0, encoded.length);
        if (element.end != encoded.length) {
            throw new NotDer("bytes follow the element");
        }
        return element;
    }

    static DerElement readAt(byte[] source, int at, int limit) {
        if (at + 2 > limit) {
            throw new NotDer("no room for a tag and a length");
        }
        int tag = source[at] & 0xFF;
        int first = source[at + 1] & 0xFF;
        int contentStart = at + 2;
        long length = first;
        if (first >= LONG_LENGTH) {
            int octets = first - LONG_LENGTH;
            if (octets == 0 || octets > MOST_LENGTH_OCTETS || contentStart + octets > limit) {
                throw new NotDer("an unreadable length");
            }
            length = 0;
            for (int index = 0; index < octets; index++) {
                length = (length << 8) | (source[contentStart + index] & 0xFF);
            }
            contentStart += octets;
        }
        if (contentStart + length > limit) {
            throw new NotDer("the element runs past its end");
        }
        return new DerElement(tag, source, at, contentStart, (int) (contentStart + length));
    }

    List<DerElement> children() {
        List<DerElement> children = new ArrayList<>();
        int at = contentStart;
        while (at < end) {
            DerElement child = readAt(source, at, end);
            children.add(child);
            at = child.end;
        }
        return children;
    }

    DerElement child(int index) {
        List<DerElement> children = children();
        if (index >= children.size()) {
            throw new NotDer("a missing element");
        }
        return children.get(index);
    }

    DerElement expect(int wanted) {
        if (tag != wanted) {
            throw new NotDer("tag " + tag + " where " + wanted + " belongs");
        }
        return this;
    }

    byte[] contents() {
        return Arrays.copyOfRange(source, contentStart, end);
    }

    byte[] whole() {
        return Arrays.copyOfRange(source, start, end);
    }

    byte[] bitStringOctets() {
        expect(BIT_STRING);
        if (end - contentStart < 1 || source[contentStart] != 0) {
            throw new NotDer("a bit string that is not whole octets");
        }
        return Arrays.copyOfRange(source, contentStart + 1, end);
    }

    String objectIdentifier() {
        expect(OBJECT_IDENTIFIER);
        if (end == contentStart) {
            throw new NotDer("an empty object identifier");
        }
        StringBuilder dotted = new StringBuilder();
        long arc = 0;
        boolean first = true;
        for (int at = contentStart; at < end; at++) {
            arc = (arc << 7) | (source[at] & 0x7F);
            if ((source[at] & 0x80) == 0) {
                if (first) {
                    long top = Math.min(arc / 40, 2);
                    dotted.append(top).append('.').append(arc - top * 40);
                    first = false;
                } else {
                    dotted.append('.').append(arc);
                }
                arc = 0;
            }
        }
        return dotted.toString();
    }

    boolean isContextTag(int number) {
        return (tag & 0xC0) == 0x80 && (tag & 0x1F) == number;
    }
}
