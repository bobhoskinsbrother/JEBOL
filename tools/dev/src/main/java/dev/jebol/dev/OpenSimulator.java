package dev.jebol.dev;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

record OpenSimulator(String identifier, String name) {

    private static final Pattern LISTED = Pattern.compile("^\\s+(.+) \\(([0-9A-F-]{36})\\) \\(Booted\\)\\s*$");

    static OpenSimulator choose(String listed, Optional<String> named) {
        List<OpenSimulator> open = listed.lines().map(LISTED::matcher).filter(Matcher::matches)
                .map(line -> new OpenSimulator(line.group(2), line.group(1))).toList();
        if (open.isEmpty()) {
            throw new IllegalArgumentException("no simulator is open: open one in Xcode, "
                    + "or start one that xcrun simctl list devices names, with xcrun simctl boot");
        }
        if (named.isPresent()) {
            return open.stream()
                    .filter(each -> each.name().equals(named.get()) || each.identifier().equals(named.get()))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                            named.get() + " is not open; open: " + describe(open)));
        }
        if (open.size() > 1) {
            throw new IllegalArgumentException("more than one simulator is open: " + describe(open)
                    + "; say which with " + DevCommand.DEVICE_SWITCH + " and its name");
        }
        return open.getFirst();
    }

    private static String describe(List<OpenSimulator> open) {
        return open.stream().map(OpenSimulator::name).collect(Collectors.joining(", "));
    }
}
