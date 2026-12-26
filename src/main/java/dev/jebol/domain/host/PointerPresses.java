package dev.jebol.domain.host;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

public final class PointerPresses {

    private final PressRule rule;

    private Optional<HeldPointer> held = Optional.empty();
    private Optional<LastPress> last = Optional.empty();
    private Optional<TwoFingers> twoFingers = Optional.empty();
    private final Set<Integer> ignored = new HashSet<>();
    private double heldAcross;
    private double heldDown;

    public PointerPresses(PressRule rule) {
        this.rule = rule;
    }

    public List<ScreenReport> take(PointerReport report, long receivedAt) {
        List<ScreenReport> reports = new ArrayList<>(passTime(receivedAt));
        reports.addAll(switch (report.change()) {
            case DOWN -> press(report, receivedAt);
            case MOVE -> move(report);
            case UP -> lift(report, true);
            case CANCEL -> lift(report, false);
        });
        return reports;
    }

    public List<ScreenReport> passTime(long now) {
        Optional<HeldPointer> due = held.filter(holding -> holding.isLongPressDue(now));
        if (due.isEmpty()) {
            return List.of();
        }
        HeldPointer holding = due.get();
        held = Optional.of(holding.longPressed());
        return List.of(new ScreenReport(ScreenEventType.ALT_DOWN, holding.pressedAt()));
    }

    private List<ScreenReport> press(PointerReport report, long receivedAt) {
        if (held.isPresent()) {
            ignored.add(report.pointer());
            HeldPointer holding = held.get();
            if (twoFingers.isEmpty() && holding.byTouch() && report.byTouch()) {
                held = Optional.of(holding.joined());
                twoFingers = Optional.of(TwoFingers.touching(heldAcross, heldDown, report));
            }
            return List.of();
        }
        heldAcross = report.across();
        heldDown = report.down();
        boolean twice = isSecondPress(report);
        last = Optional.of(new LastPress(report.button(), report.across(), report.down(), twice, false, 0));
        Set<PointerFlag> flags = readFlags(report);
        if (twice) {
            flags.add(PointerFlag.DOUBLE);
        }
        ScreenReport pressed = reportAt(pressType(report.button()), report, flags);
        OptionalLong longPressDueAt = canLongPress(report)
                ? OptionalLong.of(receivedAt + rule.longPressMilliseconds())
                : OptionalLong.empty();
        held = Optional.of(new HeldPointer(report.pointer(), report.button(), report.byTouch(), report.across(),
                report.down(), true, longPressDueAt, false, placeWithoutDouble(pressed)));
        return List.of(pressed);
    }

    private static boolean canLongPress(PointerReport report) {
        return report.byTouch() && report.button() == PointerButton.MAIN;
    }

    private static ScreenEventDetail placeWithoutDouble(ScreenReport pressed) {
        ScreenEventDetail.Pointer place = (ScreenEventDetail.Pointer) pressed.detail();
        Set<PointerFlag> flags = EnumSet.noneOf(PointerFlag.class);
        flags.addAll(place.flags());
        flags.remove(PointerFlag.DOUBLE);
        return new ScreenEventDetail.Pointer(place.across(), place.down(), flags);
    }

    private boolean isSecondPress(PointerReport report) {
        return last.filter(previous -> previous.wasTap()
                        && !previous.wasSecond()
                        && previous.button() == report.button()
                        && report.atMillis() - previous.liftedAt() <= rule.doublePressMilliseconds()
                        && isCloserThan(report.across() - previous.across(), report.down() - previous.down(),
                                rule.doublePressSlop()))
                .isPresent();
    }

    private List<ScreenReport> move(PointerReport report) {
        if (twoFingers.isPresent() && isOneOfTheTwo(report.pointer())) {
            return scrollWithTwoFingers(report);
        }
        if (ignored.contains(report.pointer())) {
            return List.of();
        }
        if (held.isEmpty()) {
            return List.of(reportAt(ScreenEventType.MOVE, report, readFlags(report)));
        }
        HeldPointer holding = held.get();
        if (holding.pointer() != report.pointer()) {
            return List.of();
        }
        heldAcross = report.across();
        heldDown = report.down();
        if (!isWithin(report.across() - holding.across(), report.down() - holding.down(), rule.touchSlop())) {
            held = Optional.of(holding.wandered());
        }
        return List.of(reportAt(ScreenEventType.MOVE, report, readFlags(report)));
    }

    private boolean isOneOfTheTwo(int pointer) {
        return held.map(HeldPointer::pointer).filter(first -> first == pointer).isPresent()
                || twoFingers.map(TwoFingers::second).filter(second -> second == pointer).isPresent();
    }

    private List<ScreenReport> scrollWithTwoFingers(PointerReport report) {
        boolean isFirst = held.map(HeldPointer::pointer).filter(first -> first == report.pointer()).isPresent();
        if (isFirst) {
            heldAcross = report.across();
            heldDown = report.down();
        }
        TwoFingers moved = isFirst
                ? twoFingers.get().firstAt(report.across(), report.down())
                : twoFingers.get().secondAt(report.across(), report.down());
        int centreAcross = (int) Math.floor(moved.centreAcross());
        int centreDown = (int) Math.floor(moved.centreDown());
        List<ScreenReport> reports = new ArrayList<>();
        int whole = (int) moved.unscrolled();
        moved = moved.scrolledBy(whole);
        boolean zooming = moved.isZooming(rule.touchSlop());
        if (whole != 0 && !zooming) {
            reports.add(new ScreenReport(ScreenEventType.SCROLL_LINE,
                    new ScreenEventDetail.Scrolled(centreAcross, centreDown, whole)));
        }
        if (zooming) {
            reports.add(new ScreenReport(ScreenEventType.ZOOM, new ScreenEventDetail.Gestured(
                    centreAcross, centreDown, moved.apart() / moved.zoomedAt(), Set.of(PointerFlag.TOUCH))));
            moved = moved.zoomed();
        }
        if (moved.isRotating() && moved.unturned() != 0) {
            reports.add(new ScreenReport(ScreenEventType.ROTATE, new ScreenEventDetail.Gestured(
                    centreAcross, centreDown, moved.unturned(), Set.of(PointerFlag.TOUCH))));
            moved = moved.turned();
        }
        twoFingers = Optional.of(moved);
        return reports;
    }

    private List<ScreenReport> lift(PointerReport report, boolean couldTap) {
        if (ignored.remove(report.pointer())) {
            twoFingers = twoFingers.filter(two -> two.second() != report.pointer());
            return List.of();
        }
        if (held.isEmpty() || held.get().pointer() != report.pointer()) {
            return List.of();
        }
        HeldPointer holding = held.get();
        held = Optional.empty();
        twoFingers = Optional.empty();
        last = last.map(previous -> previous.lifted(report.atMillis(),
                couldTap && holding.stayedInPlace() && !holding.wasLongPressed()));
        ScreenEventType lift = holding.wasLongPressed() ? ScreenEventType.ALT_UP : liftType(holding.button());
        return List.of(reportAt(lift, report, readFlags(report)));
    }

    private static Set<PointerFlag> readFlags(PointerReport report) {
        Set<PointerFlag> flags = EnumSet.noneOf(PointerFlag.class);
        if (report.control()) {
            flags.add(PointerFlag.CONTROL);
        }
        if (report.shift()) {
            flags.add(PointerFlag.SHIFT);
        }
        if (report.byTouch()) {
            flags.add(PointerFlag.TOUCH);
        }
        return flags;
    }

    private static ScreenReport reportAt(ScreenEventType type, PointerReport report, Set<PointerFlag> flags) {
        return new ScreenReport(type, new ScreenEventDetail.Pointer(
                (int) Math.floor(report.across()), (int) Math.floor(report.down()), flags));
    }

    public static ScreenEventType pressType(PointerButton button) {
        return switch (button) {
            case MAIN -> ScreenEventType.DOWN;
            case SECONDARY -> ScreenEventType.ALT_DOWN;
            case MIDDLE -> ScreenEventType.AUX_DOWN;
        };
    }

    public static ScreenEventType liftType(PointerButton button) {
        return switch (button) {
            case MAIN -> ScreenEventType.UP;
            case SECONDARY -> ScreenEventType.ALT_UP;
            case MIDDLE -> ScreenEventType.AUX_UP;
        };
    }

    private static boolean isWithin(double across, double down, double slop) {
        return across * across + down * down <= slop * slop;
    }

    private static boolean isCloserThan(double across, double down, double slop) {
        return across * across + down * down < slop * slop;
    }

    private record HeldPointer(int pointer, PointerButton button, boolean byTouch, double across, double down,
                               boolean stayedInPlace, OptionalLong longPressDueAt, boolean wasLongPressed,
                               ScreenEventDetail pressedAt) {

        HeldPointer wandered() {
            return new HeldPointer(pointer, button, byTouch, across, down, false, longPressDueAt, wasLongPressed,
                    pressedAt);
        }

        HeldPointer joined() {
            return new HeldPointer(pointer, button, byTouch, across, down, false, OptionalLong.empty(),
                    wasLongPressed, pressedAt);
        }

        HeldPointer longPressed() {
            return new HeldPointer(pointer, button, byTouch, across, down, stayedInPlace, longPressDueAt, true,
                    pressedAt);
        }

        boolean isLongPressDue(long now) {
            return stayedInPlace && !wasLongPressed
                    && longPressDueAt.isPresent() && now >= longPressDueAt.getAsLong();
        }
    }

    private record TwoFingers(int second, double firstAcross, double firstDown, double secondAcross,
                              double secondDown, double scrolledTo, double zoomedAt, boolean zooming,
                              double turnedTo, boolean rotating) {

        private static final double ROTATION_SLOP_DEGREES = 15;

        static TwoFingers touching(double firstAcross, double firstDown, PointerReport second) {
            double centre = (firstDown + second.down()) / 2;
            double apart = Math.hypot(second.across() - firstAcross, second.down() - firstDown);
            double angle = Math.toDegrees(Math.atan2(second.down() - firstDown, second.across() - firstAcross));
            return new TwoFingers(second.pointer(), firstAcross, firstDown, second.across(), second.down(), centre,
                    apart, false, angle, false);
        }

        TwoFingers firstAt(double across, double down) {
            return new TwoFingers(second, across, down, secondAcross, secondDown, scrolledTo, zoomedAt, zooming,
                    turnedTo, rotating);
        }

        TwoFingers secondAt(double across, double down) {
            return new TwoFingers(second, firstAcross, firstDown, across, down, scrolledTo, zoomedAt, zooming,
                    turnedTo, rotating);
        }

        double apart() {
            return Math.hypot(secondAcross - firstAcross, secondDown - firstDown);
        }

        double angle() {
            return Math.toDegrees(Math.atan2(secondDown - firstDown, secondAcross - firstAcross));
        }

        boolean isZooming(double slop) {
            return zooming || Math.abs(apart() - zoomedAt) > slop;
        }

        TwoFingers zoomed() {
            return new TwoFingers(second, firstAcross, firstDown, secondAcross, secondDown, scrolledTo, apart(), true,
                    turnedTo, rotating);
        }

        double unturned() {
            double turned = angle() - turnedTo;
            if (turned > 180) {
                return turned - 360;
            }
            return turned <= -180 ? turned + 360 : turned;
        }

        boolean isRotating() {
            return rotating || Math.abs(unturned()) > ROTATION_SLOP_DEGREES;
        }

        TwoFingers turned() {
            return new TwoFingers(second, firstAcross, firstDown, secondAcross, secondDown, scrolledTo, zoomedAt,
                    zooming, angle(), true);
        }

        double centreAcross() {
            return (firstAcross + secondAcross) / 2;
        }

        double centreDown() {
            return (firstDown + secondDown) / 2;
        }

        double unscrolled() {
            return centreDown() - scrolledTo;
        }

        TwoFingers scrolledBy(int whole) {
            return new TwoFingers(second, firstAcross, firstDown, secondAcross, secondDown, scrolledTo + whole,
                    zoomedAt, zooming, turnedTo, rotating);
        }
    }

    private record LastPress(PointerButton button, double across, double down, boolean wasSecond,
                             boolean wasTap, long liftedAt) {

        LastPress lifted(long at, boolean tapped) {
            return new LastPress(button, across, down, wasSecond, tapped, at);
        }
    }
}
