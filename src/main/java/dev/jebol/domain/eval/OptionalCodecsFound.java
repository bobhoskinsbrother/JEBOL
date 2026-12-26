package dev.jebol.domain.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

final class OptionalCodecsFound {

    private OptionalCodecsFound() {
    }

    private static final class FoundOncePerProcess {
        static final List<OptionalCodec> FOUND = findOnClasspath();
    }

    static List<OptionalCodec> found() {
        return FoundOncePerProcess.FOUND;
    }

    private static List<OptionalCodec> findOnClasspath() {
        List<OptionalCodec> found = new ArrayList<>();
        for (OptionalCodec each : ServiceLoader.load(OptionalCodec.class)) {
            found.add(each);
        }
        return List.copyOf(found);
    }
}
