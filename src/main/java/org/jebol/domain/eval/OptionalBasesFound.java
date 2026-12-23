package org.jebol.domain.eval;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;

final class OptionalBasesFound {

    private OptionalBasesFound() {
    }

    private static final class FoundOncePerProcess {
        static final Map<Integer, OptionalBase> FOUND = findOnClasspath();
    }

    static Optional<OptionalBase> named(int base) {
        return Optional.ofNullable(FoundOncePerProcess.FOUND.get(base));
    }

    private static Map<Integer, OptionalBase> findOnClasspath() {
        Map<Integer, OptionalBase> found = new HashMap<>();
        for (OptionalBase each : ServiceLoader.load(OptionalBase.class)) {
            found.put(each.base(), each);
        }
        return Collections.unmodifiableMap(found);
    }
}
