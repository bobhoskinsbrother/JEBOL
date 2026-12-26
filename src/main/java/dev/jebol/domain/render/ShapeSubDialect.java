package dev.jebol.domain.render;

import dev.jebol.domain.eval.DialectArguments;
import dev.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class ShapeSubDialect {

    private static final String CLOCKWISE = "sweep";
    private static final String LONG_WAY = "large";
    private static final Set<String> OPTIONS_OF_AN_ARC = Set.of(CLOCKWISE, LONG_WAY);
    private static final Set<String> COMMANDS = Set.of(
            "move", "line", "hline", "vline", "curve", "curv", "qcurve", "qcurv", "arc", "close");

    List<PathStep> readPathFrom(AnyBlockValue steps) {
        WhereRelativeStepIsMeasuredFrom walk =
                new WhereRelativeStepIsMeasuredFrom();
        List<Value> written = steps.remaining().stream()
                .map(ShapeSubDialect::readVariable).collect(Lists.snapshot());
        int at = 0;
        while (at < written.size()) {
            if (!(written.get(at) instanceof AnyWordValue command)) {
                at++;
                continue;
            }
            int ends = nextCommandStart(written, at + 1);
            walk.obey(command.canonical(),
                    command instanceof LitWordValue,
                    written.subList(at + 1, ends));
            at = ends;
        }
        return walk.path();
    }

    private static Value readVariable(Value step) {
        return step instanceof WordValue word
                && !COMMANDS.contains(word.canonical()) && !OPTIONS_OF_AN_ARC.contains(word.canonical())
                ? DialectArguments.withoutEvaluation().evaluate(word).orElse(word)
                : step;
    }

    private int nextCommandStart(List<Value> written, int from) {
        int ahead = from;
        while (ahead < written.size() && !isCommand(written.get(ahead))) {
            ahead++;
        }
        return ahead;
    }

    private static boolean isCommand(Value value) {
        return value instanceof AnyWordValue word && !OPTIONS_OF_AN_ARC.contains(word.canonical());
    }

    private static final class WhereRelativeStepIsMeasuredFrom {

        private final DrawArguments read = new DrawArguments();
        private final List<PathStep> path = new ArrayList<>();
        private double across;
        private double down;
        private double startedAcross;
        private double startedDown;

        List<PathStep> path() {
            return List.copyOf(path);
        }

        void obey(String command, boolean relative, List<Value> arguments) {
            List<PairValue> points = read.collectEveryPairIn(arguments);
            List<Double> numbers = read.collectEveryNumberIn(arguments);
            switch (command) {
                case "move" -> moveThrough(points, relative);
                case "line" -> lineThrough(points, relative);
                case "hline" -> numbers.stream().findFirst()
                        .ifPresent(to -> lineTo(relative ? across + to : to, down));
                case "vline" -> numbers.stream().findFirst()
                        .ifPresent(to -> lineTo(across, relative ? down + to : to));
                case "curve" -> drawCubicsThrough(points, relative);
                case "curv" -> drawSmoothCubicsThrough(points, relative);
                case "qcurve" -> drawQuadraticsThrough(points, relative);
                case "qcurv" -> points.stream().findFirst().ifPresent(to -> drawSmoothQuadratic(to, relative));
                case "arc" -> drawArc(points, numbers, relative,
                        hasOption(arguments, LONG_WAY), hasOption(arguments, CLOCKWISE));
                case "close" -> close();
                default -> {
                }
            }
        }

        private static boolean hasOption(List<Value> arguments, String option) {
            return arguments.stream()
                    .anyMatch(each -> each instanceof AnyWordValue word && word.canonical().equals(option));
        }

        private void moveThrough(List<PairValue> points, boolean relative) {
            for (int at = 0; at < points.size(); at++) {
                if (at > 0) {
                    lineThrough(List.of(points.get(at)), relative);
                }
                moveTo(points.get(at), relative);
            }
        }

        private void moveTo(PairValue to, boolean relative) {
            across = pointAcross(to, relative);
            down = pointDown(to, relative);
            startedAcross = across;
            startedDown = down;
            path.add(new PathStep.MoveTo(across, down));
        }

        private void lineThrough(List<PairValue> points, boolean relative) {
            for (PairValue to : points) {
                lineTo(pointAcross(to, relative), pointDown(to, relative));
            }
        }

        private void lineTo(double toAcross, double toDown) {
            across = toAcross;
            down = toDown;
            path.add(new PathStep.LineTo(across, down));
        }

        private void drawQuadraticsThrough(List<PairValue> points, boolean relative) {
            for (int at = 0; at + 1 < points.size(); at += 2) {
                drawQuadratic(pointAcross(points.get(at), relative), pointDown(points.get(at), relative),
                        points.get(at + 1), relative);
            }
        }

        private void drawSmoothQuadratic(PairValue to, boolean relative) {
            drawQuadratic(reflectedAcross(), reflectedDown(), to, relative);
        }

        private void drawQuadratic(double controlAcross, double controlDown, PairValue to, boolean relative) {
            across = pointAcross(to, relative);
            down = pointDown(to, relative);
            path.add(new PathStep.QuadraticTo(controlAcross, controlDown, across, down));
        }

        private void drawCubicsThrough(List<PairValue> points, boolean relative) {
            for (int at = 0; at + 2 < points.size(); at += 3) {
                drawCubic(pointAcross(points.get(at), relative), pointDown(points.get(at), relative),
                        points.get(at + 1), points.get(at + 2), relative);
            }
        }

        private void drawSmoothCubicsThrough(List<PairValue> points, boolean relative) {
            for (int at = 0; at + 1 < points.size(); at += 2) {
                drawCubic(reflectedAcross(), reflectedDown(), points.get(at), points.get(at + 1), relative);
            }
        }

        private void drawCubic(double firstAcross, double firstDown, PairValue second, PairValue to,
                               boolean relative) {
            double secondAcross = pointAcross(second, relative);
            double secondDown = pointDown(second, relative);
            across = pointAcross(to, relative);
            down = pointDown(to, relative);
            path.add(new PathStep.CubicTo(firstAcross, firstDown, secondAcross, secondDown, across, down));
        }

        private double reflectedAcross() {
            return switch (findStepBefore()) {
                case PathStep.CubicTo before -> 2 * across - before.secondControlAcross();
                case PathStep.QuadraticTo before -> 2 * across - before.controlAcross();
                default -> across;
            };
        }

        private double reflectedDown() {
            return switch (findStepBefore()) {
                case PathStep.CubicTo before -> 2 * down - before.secondControlDown();
                case PathStep.QuadraticTo before -> 2 * down - before.controlDown();
                default -> down;
            };
        }

        private PathStep findStepBefore() {
            return path.isEmpty() ? new PathStep.Close() : path.get(path.size() - 1);
        }

        private void drawArc(List<PairValue> points, List<Double> numbers, boolean relative,
                             boolean isLarge, boolean sweepsClockwise) {
            Optional<PairValue> end = points.stream().findFirst();
            if (end.isEmpty()) {
                return;
            }
            PairValue to = end.get();
            double radius = numbers.isEmpty() ? (Math.abs(to.x()) + Math.abs(to.y())) / 2 : numbers.get(0);
            double toAcross = pointAcross(to, relative);
            double toDown = pointDown(to, relative);
            path.addAll(new ArcBetweenPoints(across, down, toAcross, toDown,
                    radius, numbers.size() > 1 ? numbers.get(1) : radius,
                    numbers.size() > 2 ? numbers.get(2) : 0, isLarge, sweepsClockwise).drawAsCurves());
            across = toAcross;
            down = toDown;
        }

        private void close() {
            path.add(new PathStep.Close());
            across = startedAcross;
            down = startedDown;
        }

        private double pointAcross(PairValue point, boolean relative) {
            return relative ? across + point.x() : point.x();
        }

        private double pointDown(PairValue point, boolean relative) {
            return relative ? down + point.y() : point.y();
        }
    }
}
