package dev.jebol.domain.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

public final class OptionalNativesFound {

    private OptionalNativesFound() {
    }

    private static final class FoundOncePerProcess {
        static final List<OptionalNatives> FOUND = findOnClasspath();
    }

    public static List<OptionalNatives> found() {
        return FoundOncePerProcess.FOUND;
    }

    public static List<String> listAddedToCatalogue(String catalogue) {
        List<String> added = new ArrayList<>();
        for (OptionalNatives each : found()) {
            added.addAll(each.addToCatalogue(catalogue));
        }
        return List.copyOf(added);
    }

    private static List<OptionalNatives> findOnClasspath() {
        List<OptionalNatives> found = new ArrayList<>();
        for (OptionalNatives each : ServiceLoader.load(OptionalNatives.class)) {
            found.add(each);
        }
        return List.copyOf(found);
    }
}
