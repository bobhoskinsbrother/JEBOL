package dev.jebol.ios;

import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.domain.host.HeldKeys;
import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerReport;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;

import java.util.Map;
import java.util.Set;

final class BridgeInput {

    private static final int POINTER_FIELDS = 8;
    private static final int KEY_FIELDS = 3;
    private static final int RETURN = 13;
    private static final Map<String, Integer> KEYS_THAT_TYPE_A_CONTROL_CHARACTER = Map.of(
            "backspace", 8, "tab", 9, "return", RETURN);
    private static final Set<String> KEYS_THAT_TYPE_NOTHING = Set.of(
            "page-up", "page-down", "end", "home", "left", "up", "right", "down", "insert", "delete");
    private static final Map<String, PointerChange> CHANGES = Map.of(
            "down", PointerChange.DOWN, "move", PointerChange.MOVE,
            "up", PointerChange.UP, "cancel", PointerChange.CANCEL);

    private BridgeInput() {
    }

    static void deliver(String line, OneSurfaceScreen screen) {
        int space = line.indexOf(' ');
        if (space < 0) {
            return;
        }
        String rest = line.substring(space + 1);
        switch (line.substring(0, space)) {
            case "pointer" -> deliverPointer(rest.split(" "), screen);
            case "typed" -> deliverTyped(rest, screen);
            case "key" -> deliverKey(rest, screen);
            case "keyboard" -> deliverKeyboard(rest, screen);
            case "navigate" -> deliverNavigation(rest, screen);
            case "visible" -> deliverVisibility(rest, screen);
            default -> {
            }
        }
    }

    private static void deliverPointer(String[] fields, OneSurfaceScreen screen) {
        PointerChange change = fields.length == POINTER_FIELDS ? CHANGES.get(fields[0]) : null;
        if (change == null) {
            return;
        }
        try {
            screen.reportPointer(new PointerReport(change, Integer.parseInt(fields[1]), Long.parseLong(fields[2]),
                    Double.parseDouble(fields[3]), Double.parseDouble(fields[4]), PointerButton.MAIN,
                    isSet(fields[5]), isSet(fields[6]), isSet(fields[7])));
        } catch (NumberFormatException unreadable) {
            return;
        }
    }

    private static boolean isSet(String flag) {
        return flag.equals("1");
    }

    private static void deliverTyped(String text, OneSurfaceScreen screen) {
        text.codePoints()
                .map(codePoint -> codePoint == '\n' ? RETURN : codePoint)
                .forEach(codePoint -> screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(codePoint)));
    }

    private static void deliverKey(String pressed, OneSurfaceScreen screen) {
        String[] fields = pressed.split(" ");
        String name = fields[0];
        HeldKeys held = fields.length == KEY_FIELDS
                ? new HeldKeys(isSet(fields[1]), isSet(fields[2])) : HeldKeys.NONE;
        Integer typed = KEYS_THAT_TYPE_A_CONTROL_CHARACTER.get(name);
        if (typed != null) {
            screen.report(ScreenEventType.KEY, new ScreenEventDetail.Typed(typed, held));
        } else if (KEYS_THAT_TYPE_NOTHING.contains(name)) {
            screen.report(ScreenEventType.CONTROL, new ScreenEventDetail.NamedKey(name, held));
        }
    }

    private static void deliverVisibility(String shown, OneSurfaceScreen screen) {
        switch (shown) {
            case "0" -> screen.hideSurface();
            case "1" -> screen.showSurface();
            default -> {
            }
        }
    }

    private static void deliverNavigation(String direction, OneSurfaceScreen screen) {
        switch (direction) {
            case "back" -> screen.navigation().reportMoveRequest(ScreenEventType.BACK);
            case "forward" -> screen.navigation().reportMoveRequest(ScreenEventType.FORWARD);
            default -> {
            }
        }
    }

    private static void deliverKeyboard(String high, OneSurfaceScreen screen) {
        try {
            screen.measureKeyboard(Math.max(0, Integer.parseInt(high)));
        } catch (NumberFormatException unreadable) {
            return;
        }
    }
}
