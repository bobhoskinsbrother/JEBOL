package org.jebol.domain.host;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class PointerPresses {

    private final DoublePressRule rule;

    private Optional<HeldPointer> held = Optional.empty();
    private Optional<LastPress> last = Optional.empty();

    public PointerPresses(DoublePressRule rule) {
        this.rule = rule;
    }

    public List<ScreenReport> take(PointerReport report) {
        return switch (report.change()) {
            case DOWN -> press(report);
            case MOVE -> move(report);
            case UP -> lift(report, true);
            case CANCEL -> lift(report, false);
        };
    }

    private List<ScreenReport> press(PointerReport report) {
        if (held.isPresent()) {
            return List.of();
        }
        boolean twice = isSecondPress(report);
        held = Optional.of(new HeldPointer(report.pointer(), report.button(), report.across(), report.down(), true));
        last = Optional.of(new LastPress(report.button(), report.across(), report.down(), twice, false, 0));
        Set<PointerFlag> flags = readFlags(report);
        if (twice) {
            flags.add(PointerFlag.DOUBLE);
        }
        return List.of(reportAt(pressType(report.button()), report, flags));
    }

    private boolean isSecondPress(PointerReport report) {
        return last.filter(previous -> previous.wasTap()
                        && !previous.wasSecond()
                        && previous.button() == report.button()
                        && report.atMillis() - previous.liftedAt() <= rule.windowMilliseconds()
                        && isCloserThan(report.across() - previous.across(), report.down() - previous.down(),
                                rule.doublePressSlop()))
                .isPresent();
    }

    private List<ScreenReport> move(PointerReport report) {
        if (held.isEmpty()) {
            return List.of(reportAt(ScreenEventType.MOVE, report, readFlags(report)));
        }
        HeldPointer holding = held.get();
        if (holding.pointer() != report.pointer()) {
            return List.of();
        }
        if (!isWithin(report.across() - holding.across(), report.down() - holding.down(), rule.touchSlop())) {
            held = Optional.of(holding.wandered());
        }
        return List.of(reportAt(ScreenEventType.MOVE, report, readFlags(report)));
    }

    private List<ScreenReport> lift(PointerReport report, boolean couldTap) {
        if (held.isEmpty() || held.get().pointer() != report.pointer()) {
            return List.of();
        }
        HeldPointer holding = held.get();
        held = Optional.empty();
        last = last.map(previous -> previous.lifted(report.atMillis(), couldTap && holding.stayedInPlace()));
        return List.of(reportAt(liftType(holding.button()), report, readFlags(report)));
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

    private record HeldPointer(int pointer, PointerButton button, double across, double down,
                               boolean stayedInPlace) {

        HeldPointer wandered() {
            return new HeldPointer(pointer, button, across, down, false);
        }
    }

    private record LastPress(PointerButton button, double across, double down, boolean wasSecond,
                             boolean wasTap, long liftedAt) {

        LastPress lifted(long at, boolean tapped) {
            return new LastPress(button, across, down, wasSecond, tapped, at);
        }
    }
}
