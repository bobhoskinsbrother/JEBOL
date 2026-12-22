package org.jebol.domain.eval.crypto;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public final class EllipticCurveKey implements ReleasableKey {

    private boolean handedBack;

    @Override
    public void release() {
        handedBack = true;
    }

    @Override
    public boolean released() {
        return handedBack;
    }

    private static final SecureRandom RANDOMLY = new SecureRandom();

    private String curveName;
    private int coordinateWidth;
    private WeierstrassCurve computedHere;
    private BigInteger privateNumber;
    private WeierstrassCurve.Point publicPoint;
    private MontgomeryCurve exchangedHere;
    private byte[] scalar;
    private byte[] publicU;

    private EllipticCurveKey(WeierstrassCurve curve, BigInteger privateNumber,
            WeierstrassCurve.Point publicPoint, String curveName) {
        this.curveName = curveName;
        this.coordinateWidth = curve.coordinateWidth();
        this.computedHere = curve;
        this.privateNumber = privateNumber;
        this.publicPoint = publicPoint;
    }

    private EllipticCurveKey(MontgomeryCurve curve, byte[] scalar, String curveName) {
        this.curveName = curveName;
        this.coordinateWidth = curve.width();
        this.exchangedHere = curve;
        this.scalar = scalar;
        this.publicU = curve.publicFor(scalar);
    }

    private boolean hasTwoCoordinates() {
        return computedHere != null;
    }

    public boolean startAgainOn(String wantedCurve) {
        Optional<EllipticCurveKey> fresh = onCurve(wantedCurve);
        if (fresh.isEmpty()) {
            return false;
        }
        EllipticCurveKey made = fresh.get();
        this.curveName = made.curveName;
        this.coordinateWidth = made.coordinateWidth;
        this.computedHere = made.computedHere;
        this.privateNumber = made.privateNumber;
        this.publicPoint = made.publicPoint;
        this.exchangedHere = made.exchangedHere;
        this.scalar = made.scalar;
        this.publicU = made.publicU;
        this.handedBack = false;
        return true;
    }

    public String curveName() {
        return curveName;
    }

    public static Optional<EllipticCurveKey> onCurve(String curveName) {
        Optional<WeierstrassCurve> carriedHere = CarriedCurves.named(curveName);
        if (carriedHere.isPresent()) {
            WeierstrassCurve curve = carriedHere.get();
            BigInteger privateNumber = curve.drawPrivateNumber(RANDOMLY);
            return Optional.of(new EllipticCurveKey(curve, privateNumber,
                    curve.multiplyGenerator(privateNumber), curveName));
        }
        return MontgomeryCurve.named(curveName)
                .map(curve -> new EllipticCurveKey(curve, curve.drawScalar(RANDOMLY), curveName));
    }

    public byte[] publishPoint() {
        if (hasTwoCoordinates()) {
            return writeCoordinates(publicPoint.x(), publicPoint.y());
        }
        return publicU.clone();
    }

    private byte[] writeCoordinates(BigInteger x, BigInteger y) {
        byte[] written = new byte[1 + (2 * coordinateWidth)];
        written[0] = 0x04;
        writeCoordinate(x, written, 1);
        writeCoordinate(y, written, 1 + coordinateWidth);
        return written;
    }

    private void writeCoordinate(BigInteger value, byte[] into, int at) {
        byte[] raw = value.toByteArray();
        int from = raw.length > coordinateWidth ? raw.length - coordinateWidth : 0;
        int taking = Math.min(raw.length, coordinateWidth);
        System.arraycopy(raw, from, into, at + coordinateWidth - taking, taking);
    }

    public Optional<byte[]> agreeWith(byte[] peersPoint) {
        if (handedBack) {
            return Optional.empty();
        }
        if (hasTwoCoordinates()) {
            return computedHere.pointFromWire(peersPoint)
                    .map(theirs -> computedHere.writeCoordinateOnWire(
                            computedHere.multiply(theirs, privateNumber).x()));
        }
        return exchangedHere.agree(scalar, peersPoint);
    }

    public Optional<byte[]> signWithNewKey(byte[] hash) {
        if (handedBack || !startAgainOn(curveName) || !hasTwoCoordinates()) {
            return Optional.empty();
        }
        BigInteger[] pair = computedHere.signOver(privateNumber, hash, RANDOMLY);
        return Optional.of(writeDerSequenceOfTwoIntegers(pair[0], pair[1]));
    }

    public boolean verifies(byte[] hash, byte[] signature) {
        if (handedBack || !hasTwoCoordinates()) {
            return false;
        }
        return readTwoIntegersFrom(signature)
                .filter(pair -> computedHere.verifiesSignature(publicPoint, hash, pair[0], pair[1]))
                .isPresent();
    }

    public static boolean verifiesWithPublishedPoint(
            byte[] point, String curveName, byte[] hash, byte[] signature) {

        return CarriedCurves.named(curveName)
                .flatMap(curve -> curve.pointFromWire(point)
                        .flatMap(theirs -> readTwoIntegersFrom(signature)
                                .filter(pair -> curve.verifiesSignature(theirs, hash, pair[0], pair[1]))))
                .isPresent();
    }

    public static Optional<byte[]> signOnCurveOfPoint(byte[] point, String curveName, byte[] hash) {
        return CarriedCurves.named(curveName)
                .flatMap(curve -> curve.pointFromWire(point))
                .flatMap(accepted -> onCurve(curveName))
                .flatMap(key -> key.signWithNewKey(hash));
    }

    private static final int DER_SEQUENCE = 0x30;
    private static final int DER_INTEGER = 0x02;

    private static byte[] writeDerSequenceOfTwoIntegers(
            BigInteger first, BigInteger second) {

        byte[] left = derInteger(first);
        byte[] right = derInteger(second);
        int content = left.length + right.length;
        byte[] header = content < 0x80
                ? new byte[] {(byte) DER_SEQUENCE, (byte) content}
                : new byte[] {(byte) DER_SEQUENCE, (byte) 0x81, (byte) content};
        byte[] written = new byte[header.length + content];
        System.arraycopy(header, 0, written, 0, header.length);
        System.arraycopy(left, 0, written, header.length, left.length);
        System.arraycopy(right, 0, written, header.length + left.length, right.length);
        return written;
    }

    private static byte[] derInteger(BigInteger value) {
        byte[] magnitude = value.toByteArray();
        byte[] written = new byte[2 + magnitude.length];
        written[0] = (byte) DER_INTEGER;
        written[1] = (byte) magnitude.length;
        System.arraycopy(magnitude, 0, written, 2, magnitude.length);
        return written;
    }

    private static Optional<BigInteger[]> readTwoIntegersFrom(byte[] signature) {
        if (signature.length < 8 || (signature[0] & 0xFF) != DER_SEQUENCE) {
            return Optional.empty();
        }
        int firstInteger = (signature[1] & 0xFF) == 0x81 ? 3 : 2;
        int content = (signature[1] & 0xFF) == 0x81
                ? signature[2] & 0xFF
                : signature[1] & 0xFF;
        if (content != signature.length - firstInteger) {
            return Optional.empty();
        }
        Optional<BigInteger> first = readDerIntegerAt(signature, firstInteger);
        if (first.isEmpty()) {
            return Optional.empty();
        }
        int after = firstInteger + 2 + (signature[firstInteger + 1] & 0xFF);
        return readDerIntegerAt(signature, after)
                .map(second -> new BigInteger[] {first.get(), second});
    }

    private static Optional<BigInteger> readDerIntegerAt(byte[] written, int at) {
        if (at + 1 >= written.length || (written[at] & 0xFF) != DER_INTEGER) {
            return Optional.empty();
        }
        int length = written[at + 1] & 0xFF;
        if (length == 0 || at + 2 + length > written.length) {
            return Optional.empty();
        }
        return Optional.of(new BigInteger(
                Arrays.copyOfRange(written, at + 2, at + 2 + length)));
    }

    public static List<String> carriedCurveNames() {
        List<String> names = new ArrayList<>(curveNamesInCataloguesOrder());
        names.removeIf(name -> CarriedCurves.named(name).isEmpty() && MontgomeryCurve.named(name).isEmpty());
        return List.copyOf(names);
    }

    public static List<String> curveNamesInCataloguesOrder() {
        return List.of("secp192r1", "secp224r1", "secp256r1",
                "secp384r1", "secp521r1", "secp192k1", "secp224k1", "secp256k1",
                "bp256r1", "bp384r1", "bp512r1", "curve25519", "curve448");
    }
}
