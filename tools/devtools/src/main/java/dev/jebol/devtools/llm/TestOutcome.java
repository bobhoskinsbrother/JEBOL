package dev.jebol.devtools.llm;

import java.util.Locale;

record TestOutcome(String name, String why, int step, int milliseconds, String windows) {

    private static final int WHOLE_TEST = 0;

    static TestOutcome failed(String name, String why) {
        return new TestOutcome(name, why, WHOLE_TEST, 0, "");
    }

    boolean hasPassed() {
        return why.isEmpty();
    }

    TestOutcome seeing(String described) {
        return new TestOutcome(name, why, step, milliseconds, described);
    }

    String describeTime() {
        return describeTime(milliseconds);
    }

    static String describeTime(long milliseconds) {
        return String.format(Locale.ROOT, "%.1f s", milliseconds / 1000.0);
    }
}
