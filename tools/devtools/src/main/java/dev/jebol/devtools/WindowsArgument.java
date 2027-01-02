package dev.jebol.devtools;

import java.util.regex.Pattern;

record WindowsArgument(String meant) {

    private static final Pattern BACKSLASHES_BEFORE_QUOTE = Pattern.compile("(\\\\*)\"");
    private static final Pattern BACKSLASHES_AT_END = Pattern.compile("(\\\\+)$");

    String write() {
        if (!meant.contains("\"")) {
            return meant;
        }
        String escaped = BACKSLASHES_BEFORE_QUOTE.matcher(meant).replaceAll("$1$1\\\\\"");
        return '"' + BACKSLASHES_AT_END.matcher(escaped).replaceAll("$1$1") + '"';
    }
}
