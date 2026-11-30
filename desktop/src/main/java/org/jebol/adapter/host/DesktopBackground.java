package org.jebol.adapter.host;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

import java.util.Optional;

public interface DesktopBackground extends BackgroundPort {

    void hear(Fired fired);

    Optional<Firing> find(String name);

    default boolean rearmIfEarly(Fired fired) {
        return false;
    }
}
