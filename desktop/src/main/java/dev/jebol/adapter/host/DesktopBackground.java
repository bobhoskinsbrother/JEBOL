package dev.jebol.adapter.host;

import dev.jebol.domain.host.BackgroundPort;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;

import java.util.Optional;

public interface DesktopBackground extends BackgroundPort {

    void hear(Fired fired);

    Optional<Firing> find(String name);

    default boolean rearmIfEarly(Fired fired) {
        return false;
    }
}
