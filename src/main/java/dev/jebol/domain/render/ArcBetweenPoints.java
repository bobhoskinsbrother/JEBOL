package dev.jebol.domain.render;

import java.util.ArrayList;
import java.util.List;

record ArcBetweenPoints(
        double fromAcross, double fromDown, double toAcross, double toDown,
        double radiusAcross, double radiusDown, double degreesTurned,
        boolean isLarge, boolean sweepsClockwise) {

    private static final double NOTHING = 1e-9;
    private static final double MOST_THE_RADII_GROW_SQUARED = 10;
    private static final double QUARTER_TURN = Math.PI / 2;
    private static final double FULL_TURN = Math.PI * 2;

    List<PathStep> drawAsCurves() {
        if (Math.hypot(toAcross - fromAcross, toDown - fromDown) < NOTHING) {
            return List.of();
        }
        if (Math.abs(radiusAcross) < NOTHING || Math.abs(radiusDown) < NOTHING) {
            return drawAsLine();
        }
        double shortfallSquared = measureShortfallSquared();
        if (shortfallSquared > MOST_THE_RADII_GROW_SQUARED) {
            return drawAsLine();
        }
        double growth = Math.sqrt(Math.max(shortfallSquared, 1));
        return drawOnEllipse(Math.abs(radiusAcross) * growth, Math.abs(radiusDown) * growth);
    }

    private List<PathStep> drawAsLine() {
        return List.of(new PathStep.LineTo(toAcross, toDown));
    }

    private double measureShortfallSquared() {
        double across = halfWayBackAcross() / radiusAcross;
        double down = halfWayBackDown() / radiusDown;
        return across * across + down * down;
    }

    private double halfWayBackAcross() {
        return cosine() * (fromAcross - toAcross) / 2 + sine() * (fromDown - toDown) / 2;
    }

    private double halfWayBackDown() {
        return cosine() * (fromDown - toDown) / 2 - sine() * (fromAcross - toAcross) / 2;
    }

    private double cosine() {
        return Math.cos(Math.toRadians(degreesTurned));
    }

    private double sine() {
        return Math.sin(Math.toRadians(degreesTurned));
    }

    private List<PathStep> drawOnEllipse(double wide, double high) {
        double startAcross = halfWayBackAcross() / wide;
        double startDown = halfWayBackDown() / high;
        double reachSquared = startAcross * startAcross + startDown * startDown;
        double aside = Math.sqrt(Math.max(1 / reachSquared - 1, 0)) * (isLarge == sweepsClockwise ? -1 : 1);
        double centreAcross = aside * startDown;
        double centreDown = -aside * startAcross;

        double begins = Math.atan2(startDown - centreDown, startAcross - centreAcross);
        double ends = Math.atan2(-startDown - centreDown, -startAcross - centreAcross);
        Ellipse ellipse = new Ellipse(
                (fromAcross + toAcross) / 2 + cosine() * wide * centreAcross - sine() * high * centreDown,
                (fromDown + toDown) / 2 + sine() * wide * centreAcross + cosine() * high * centreDown,
                wide, high, cosine(), sine());
        return drawTurn(ellipse, begins, turnInDirectionAsked(ends - begins));
    }

    private double turnInDirectionAsked(double turn) {
        if (sweepsClockwise) {
            return turn < 0 ? turn + FULL_TURN : turn;
        }
        return turn > 0 ? turn - FULL_TURN : turn;
    }

    private List<PathStep> drawTurn(Ellipse ellipse, double begins, double turn) {
        int pieces = Math.max(1, (int) Math.ceil(Math.abs(turn) / QUARTER_TURN - NOTHING));
        double each = turn / pieces;
        double handle = 4.0 / 3 * Math.tan(each / 4);
        List<PathStep> curves = new ArrayList<>();
        for (int piece = 0; piece < pieces; piece++) {
            double from = begins + piece * each;
            double to = from + each;
            boolean isLast = piece == pieces - 1;
            curves.add(new PathStep.CubicTo(
                    ellipse.acrossAt(from) + handle * ellipse.acrossHeadingAt(from),
                    ellipse.downAt(from) + handle * ellipse.downHeadingAt(from),
                    ellipse.acrossAt(to) - handle * ellipse.acrossHeadingAt(to),
                    ellipse.downAt(to) - handle * ellipse.downHeadingAt(to),
                    isLast ? toAcross : ellipse.acrossAt(to),
                    isLast ? toDown : ellipse.downAt(to)));
        }
        return List.copyOf(curves);
    }

    private record Ellipse(double centreAcross, double centreDown, double wide, double high,
                           double cosine, double sine) {

        double acrossAt(double angle) {
            return centreAcross + cosine * wide * Math.cos(angle) - sine * high * Math.sin(angle);
        }

        double downAt(double angle) {
            return centreDown + sine * wide * Math.cos(angle) + cosine * high * Math.sin(angle);
        }

        double acrossHeadingAt(double angle) {
            return -cosine * wide * Math.sin(angle) - sine * high * Math.cos(angle);
        }

        double downHeadingAt(double angle) {
            return -sine * wide * Math.sin(angle) + cosine * high * Math.cos(angle);
        }
    }
}
