package org.jebol.domain.host;

public record Fired(Firing.Kind kind, String name, boolean startedTheApp) {

    public Fired(Firing.Kind kind, String name) {
        this(kind, name, false);
    }
}
