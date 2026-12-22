package org.jebol.domain.eval.crypto;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;

final class WeierstrassCurve {

    record Point(BigInteger x, BigInteger y) {

        static final Point INFINITY = new Point(null, null);

        boolean isInfinity() {
            return x == null;
        }
    }

    private final BigInteger prime;
    private final BigInteger coefficientA;
    private final BigInteger coefficientB;
    private final Point generator;
    private final BigInteger order;
    private final int coordinateWidth;

    WeierstrassCurve(CurveParameters parameters) {
        this.prime = new BigInteger(parameters.prime(), 16);
        this.coefficientA = new BigInteger(parameters.coefficientA(), 16);
        this.coefficientB = new BigInteger(parameters.coefficientB(), 16);
        this.generator = new Point(
                new BigInteger(parameters.generatorX(), 16), new BigInteger(parameters.generatorY(), 16));
        this.order = new BigInteger(parameters.order(), 16);
        this.coordinateWidth = (this.prime.bitLength() + 7) / 8;
    }

    int coordinateWidth() {
        return coordinateWidth;
    }

    BigInteger order() {
        return order;
    }

    boolean holds(Point point) {
        if (point.isInfinity()) {
            return true;
        }
        BigInteger left = point.y().multiply(point.y()).mod(prime);
        BigInteger right = point.x().multiply(point.x()).add(coefficientA)
                .multiply(point.x()).add(coefficientB).mod(prime);
        return left.equals(right);
    }

    boolean hasValidGenerator() {
        return holds(generator) && multiply(generator, order).isInfinity();
    }

    Point doublePoint(Point point) {
        if (point.isInfinity() || point.y().signum() == 0) {
            return Point.INFINITY;
        }
        BigInteger slope = point.x().multiply(point.x()).multiply(BigInteger.valueOf(3))
                .add(coefficientA)
                .multiply(point.y().add(point.y()).modInverse(prime))
                .mod(prime);
        return fromSlope(slope, point.x(), point.x(), point.y());
    }

    Point addPoints(Point left, Point right) {
        if (left.isInfinity()) {
            return right;
        }
        if (right.isInfinity()) {
            return left;
        }
        if (left.x().equals(right.x())) {
            return left.y().equals(right.y()) ? doublePoint(left) : Point.INFINITY;
        }
        BigInteger slope = right.y().subtract(left.y())
                .multiply(right.x().subtract(left.x()).modInverse(prime))
                .mod(prime);
        return fromSlope(slope, left.x(), right.x(), left.y());
    }

    private Point fromSlope(BigInteger slope,
            BigInteger leftX, BigInteger rightX, BigInteger leftY) {

        BigInteger x = slope.multiply(slope).subtract(leftX).subtract(rightX).mod(prime);
        return new Point(x, slope.multiply(leftX.subtract(x)).subtract(leftY).mod(prime));
    }

    Point multiply(Point point, BigInteger by) {
        Point running = Point.INFINITY;
        for (int bit = by.bitLength() - 1; bit >= 0; bit--) {
            running = doublePoint(running);
            if (by.testBit(bit)) {
                running = addPoints(running, point);
            }
        }
        return running;
    }

    Point multiplyGenerator(BigInteger by) {
        return multiply(generator, by);
    }

    BigInteger drawPrivateNumber(SecureRandom randomly) {
        BigInteger chosen;
        do {
            chosen = new BigInteger(order.bitLength(), randomly);
        } while (chosen.signum() == 0 || chosen.compareTo(order) >= 0);
        return chosen;
    }

    BigInteger[] signOver(
            BigInteger privateNumber, byte[] hash, SecureRandom randomly) {

        BigInteger digest = truncateToOrderBits(hash);
        while (true) {
            BigInteger chosen = drawPrivateNumber(randomly);
            Point marker = multiplyGenerator(chosen);
            BigInteger first = marker.x().mod(order);
            if (first.signum() == 0) {
                continue;
            }
            BigInteger second = chosen.modInverse(order)
                    .multiply(digest.add(first.multiply(privateNumber)))
                    .mod(order);
            if (second.signum() != 0) {
                return new BigInteger[] {first, second};
            }
        }
    }

    boolean verifiesSignature(
            Point publicPoint, byte[] hash, BigInteger first, BigInteger second) {

        if (first.signum() <= 0 || second.signum() <= 0
                || first.compareTo(order) >= 0 || second.compareTo(order) >= 0) {
            return false;
        }
        BigInteger digest = truncateToOrderBits(hash);
        BigInteger inverse = second.modInverse(order);
        Point marker = addPoints(
                multiplyGenerator(digest.multiply(inverse).mod(order)),
                multiply(publicPoint, first.multiply(inverse).mod(order)));
        return !marker.isInfinity() && marker.x().mod(order).equals(first);
    }

    private BigInteger truncateToOrderBits(byte[] hash) {
        BigInteger whole = new BigInteger(1, hash);
        int beyondOrder = hash.length * 8 - order.bitLength();
        return beyondOrder > 0 ? whole.shiftRight(beyondOrder) : whole;
    }

    Optional<Point> pointFromWire(byte[] written) {
        if (written.length != 1 + 2 * coordinateWidth || written[0] != 0x04) {
            return Optional.empty();
        }
        Point read = new Point(
                new BigInteger(1, Arrays.copyOfRange(written, 1, 1 + coordinateWidth)),
                new BigInteger(1, Arrays.copyOfRange(written, 1 + coordinateWidth, written.length)));
        return holds(read) ? Optional.of(read) : Optional.empty();
    }

    byte[] writeCoordinateOnWire(BigInteger coordinate) {
        byte[] written = new byte[coordinateWidth];
        byte[] raw = coordinate.toByteArray();
        int taking = Math.min(raw.length, coordinateWidth);
        System.arraycopy(raw, raw.length - taking, written,
                coordinateWidth - taking, taking);
        return written;
    }
}
