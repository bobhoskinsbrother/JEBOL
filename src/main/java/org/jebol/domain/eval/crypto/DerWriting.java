package org.jebol.domain.eval.crypto;

import java.math.BigInteger;
import java.util.Arrays;

final class DerWriting {

    private static final int SET = 0x31;
    private static final int NULL = 0x05;
    private static final int CONTEXT_CONSTRUCTED = 0xA0;
    private static final int LONG_LENGTH = 0x80;
    private static final int SEVEN_BITS = 7;

    private DerWriting() {
    }

    static byte[] sequence(byte[]... parts) {
        return element(DerElement.SEQUENCE, join(parts));
    }

    static byte[] set(byte[]... parts) {
        return element(SET, join(parts));
    }

    static byte[] explicit(int number, byte[] inner) {
        return element(CONTEXT_CONSTRUCTED | number, inner);
    }

    static byte[] integer(BigInteger value) {
        return element(DerElement.INTEGER, value.toByteArray());
    }

    static byte[] integer(long value) {
        return integer(BigInteger.valueOf(value));
    }

    static byte[] octetString(byte[] contents) {
        return element(DerElement.OCTET_STRING, contents);
    }

    static byte[] nothing() {
        return element(NULL, new byte[0]);
    }

    static byte[] objectIdentifier(String dotted) {
        String[] arcs = dotted.split("\\.");
        byte[][] written = new byte[arcs.length - 1][];
        written[0] = writeArc(Long.parseLong(arcs[0]) * 40 + Long.parseLong(arcs[1]));
        for (int at = 2; at < arcs.length; at++) {
            written[at - 1] = writeArc(Long.parseLong(arcs[at]));
        }
        return element(DerElement.OBJECT_IDENTIFIER, join(written));
    }

    private static byte[] writeArc(long arc) {
        int groups = 1;
        while ((arc >>> (SEVEN_BITS * groups)) != 0) {
            groups++;
        }
        byte[] written = new byte[groups];
        for (int group = 0; group < groups; group++) {
            int seven = (int) ((arc >>> (SEVEN_BITS * (groups - 1 - group))) & 0x7F);
            written[group] = (byte) (group == groups - 1 ? seven : seven | 0x80);
        }
        return written;
    }

    private static byte[] element(int tag, byte[] contents) {
        byte[] header = writeHeader(tag, contents.length);
        byte[] written = Arrays.copyOf(header, header.length + contents.length);
        System.arraycopy(contents, 0, written, header.length, contents.length);
        return written;
    }

    private static byte[] writeHeader(int tag, int length) {
        if (length < LONG_LENGTH) {
            return new byte[] {(byte) tag, (byte) length};
        }
        int octets = (Integer.SIZE - Integer.numberOfLeadingZeros(length) + 7) / 8;
        byte[] header = new byte[2 + octets];
        header[0] = (byte) tag;
        header[1] = (byte) (LONG_LENGTH | octets);
        for (int at = 0; at < octets; at++) {
            header[2 + at] = (byte) (length >>> (8 * (octets - 1 - at)));
        }
        return header;
    }

    static byte[] join(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        byte[] joined = new byte[total];
        int at = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, joined, at, part.length);
            at += part.length;
        }
        return joined;
    }
}
