package org.jebol.domain.host;

public record Firing(Kind kind, String name, Timing timing, String script) {

    public enum Kind {
        JOB,
        ALARM
    }
}
