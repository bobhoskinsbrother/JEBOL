package org.jebol.domain.eval.bincode;

import java.util.Map;
import java.util.Optional;

record BincodeFloat(BincodeNumber bits) {

    private static final BincodeFloat HALF = of(2, true);
    private static final BincodeFloat SINGLE = of(4, true);
    private static final BincodeFloat DOUBLE = of(8, true);

    private static final Map<String, BincodeFloat> BY_CODE = Map.ofEntries(
            Map.entry("float16", HALF),
            Map.entry("f16", HALF),
            Map.entry("f16le", HALF),
            Map.entry("f16be", of(2, false)),
            Map.entry("float", SINGLE),
            Map.entry("f32", SINGLE),
            Map.entry("f32le", SINGLE),
            Map.entry("f32be", of(4, false)),
            Map.entry("double", DOUBLE),
            Map.entry("f64", DOUBLE),
            Map.entry("f64le", DOUBLE),
            Map.entry("f64be", of(8, false)));

    private static BincodeFloat of(int width, boolean leastFirst) {
        return new BincodeFloat(new BincodeNumber(width, false, leastFirst));
    }

    static Optional<BincodeFloat> named(String code) {
        return Optional.ofNullable(BY_CODE.get(code));
    }

    int width() {
        return bits.width();
    }

    byte[] write(double number) {
        return bits.write(switch (width()) {
            case Short.BYTES -> HalfFloats.cutToHalf((float) number);
            case Integer.BYTES -> Float.floatToIntBits((float) number);
            default -> Double.doubleToLongBits(number);
        });
    }

    double read(byte[] octets) {
        long read = bits.read(octets);
        return switch (width()) {
            case Short.BYTES -> HalfFloats.asFloat((short) read);
            case Integer.BYTES -> Float.intBitsToFloat((int) read);
            default -> Double.longBitsToDouble(read);
        };
    }
}
