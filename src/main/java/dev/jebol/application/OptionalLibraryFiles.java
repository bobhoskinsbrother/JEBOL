package dev.jebol.application;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

final class OptionalLibraryFiles {

    private OptionalLibraryFiles() {
    }

    private static final class FoundOncePerProcess {
        static final List<OptionalLibraryFile> FOUND = findOnClasspath();
    }

    static List<OptionalLibraryFile> found() {
        return FoundOncePerProcess.FOUND;
    }

    private static List<OptionalLibraryFile> findOnClasspath() {
        List<OptionalLibraryFile> found = new ArrayList<>();
        for (OptionalLibraryFile each : ServiceLoader.load(OptionalLibraryFile.class)) {
            found.add(each);
        }
        return List.copyOf(found);
    }
}
