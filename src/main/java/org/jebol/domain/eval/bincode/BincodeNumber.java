package org.jebol.domain.eval.bincode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

record BincodeNumber(int width, boolean signed, boolean leastFirst) {

    private static final int BITS_BYTE = 8;
    private static final int LARGEST_WIDTH = 8;
    private static final int OCTET = 0xFF;

    private static final Map<String, BincodeNumber> READ = byCode(List.of(
            "ui8", "si8", "ui16", "ui16be", "ui16le", "si16", "si16be", "si16le",
            "ui24", "ui24be", "ui24le", "si24", "si24be", "ui32", "ui32be", "ui32le",
            "si32", "si32be", "si32le", "ui64", "ui64be", "ui64le"));

    private static final Map<String, BincodeNumber> WRITTEN = byCode(List.of(
            "ui8", "si8", "ui16", "ui16be", "ui16le", "si16", "ui24", "ui24be", "ui24le", "si24",
            "ui32", "ui32be", "ui32le", "si32", "ui64", "ui64be", "ui64le", "si64"));

    private static final Map<String, BincodeNumber> LENGTH_READ = byCode(List.of(
            "ui8", "ui16", "ui16le", "ui24", "ui24le", "ui32", "ui32le"));

    private static final Map<String, BincodeNumber> LENGTH_WRITTEN = byCode(List.of(
            "ui8", "ui16", "ui16le", "ui16be", "ui24", "ui24le", "ui24be", "ui32", "ui32le", "ui32be"));

    private static final String BYTES = "bytes";

    private static Map<String, BincodeNumber> byCode(List<String> codes) {
        Map<String, BincodeNumber> numbers = new HashMap<>();
        for (String code : codes) {
            String bits = code.replaceAll("[a-z]", "");
            numbers.put(code, new BincodeNumber(
                    Integer.parseInt(bits) / BITS_BYTE, code.startsWith("si"), code.endsWith("le")));
        }
        return numbers;
    }

    static Optional<BincodeNumber> readBy(String code) {
        return Optional.ofNullable(READ.get(code));
    }

    static Optional<BincodeNumber> writtenBy(String code) {
        return Optional.ofNullable(WRITTEN.get(code));
    }

    static Optional<BincodeNumber> lengthReadBy(String code) {
        return lengthNumber(code, LENGTH_READ);
    }

    static Optional<BincodeNumber> lengthWrittenBy(String code) {
        return lengthNumber(code, LENGTH_WRITTEN);
    }

    private static Optional<BincodeNumber> lengthNumber(String code, Map<String, BincodeNumber> known) {
        return code.endsWith(BYTES)
                ? Optional.ofNullable(known.get(code.substring(0, code.length() - BYTES.length())))
                : Optional.empty();
    }

    boolean canHold(long number) {
        if (width == LARGEST_WIDTH) {
            return true;
        }
        if (signed) {
            return Math.abs(number) <= largest() && number != Long.MIN_VALUE;
        }
        long smallest = width == Integer.BYTES ? -largest() : Integer.MIN_VALUE;
        return number <= largest() && number >= smallest;
    }

    long largest() {
        return (1L << (width * BITS_BYTE - (signed ? 1 : 0))) - 1;
    }

    byte[] write(long number) {
        byte[] octets = new byte[width];
        for (int at = 0; at < width; at++) {
            octets[at] = (byte) (number >>> shiftAt(at));
        }
        return octets;
    }

    long read(byte[] octets) {
        long number = 0;
        for (int at = 0; at < width; at++) {
            number |= (long) (octets[at] & OCTET) << shiftAt(at);
        }
        int unused = Long.SIZE - width * BITS_BYTE;
        return signed ? number << unused >> unused : number;
    }

    private int shiftAt(int octet) {
        return (leastFirst ? octet : width - 1 - octet) * BITS_BYTE;
    }
}
