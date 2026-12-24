package org.jebol.android;

import java.util.Optional;
import java.util.function.Supplier;

final class AppInUse {

    private Optional<CarriedApp> app = Optional.empty();

    synchronized CarriedApp change(Supplier<CarriedApp> next) {
        CarriedApp changed = next.get();
        app = Optional.of(changed);
        return changed;
    }

    synchronized Optional<String> readText(String name) {
        return app.flatMap(held -> held.readText(name));
    }
}
