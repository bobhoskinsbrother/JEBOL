package org.jebol.adapter.cli;

import java.util.Locale;
import java.util.regex.Pattern;

final class ScriptUrl {

    private static final String SECURE = "https://";
    private static final String IN_THE_CLEAR = "http://";
    private static final Pattern ON_THIS_MACHINE = Pattern.compile(
            "http://(localhost|127(\\.\\d{1,3}){3}|\\[::1\\])(:\\d{1,5})?(/.*)?");

    private ScriptUrl() {
    }

    static boolean isOne(String written) {
        String lowered = written.toLowerCase(Locale.ROOT);
        if (lowered.startsWith(IN_THE_CLEAR) && !ON_THIS_MACHINE.matcher(lowered).matches()) {
            throw new IllegalArgumentException("a script comes from another machine over https alone, not http");
        }
        return lowered.startsWith(SECURE) || lowered.startsWith(IN_THE_CLEAR);
    }
}
