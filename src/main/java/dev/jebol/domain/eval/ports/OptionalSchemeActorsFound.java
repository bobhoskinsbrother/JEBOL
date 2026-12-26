package dev.jebol.domain.eval.ports;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;

public final class OptionalSchemeActorsFound {

    private OptionalSchemeActorsFound() {
    }

    private static final class FoundOncePerProcess {
        static final Map<String, OptionalSchemeActor> BY_SCHEME = findOnClasspath();
    }

    public static Optional<OptionalSchemeActor> findFor(String schemeName) {
        return Optional.ofNullable(FoundOncePerProcess.BY_SCHEME.get(schemeName));
    }

    private static Map<String, OptionalSchemeActor> findOnClasspath() {
        Map<String, OptionalSchemeActor> found = new HashMap<>();
        for (OptionalSchemeActor each : ServiceLoader.load(OptionalSchemeActor.class)) {
            found.put(each.schemeName(), each);
        }
        return Collections.unmodifiableMap(found);
    }
}
