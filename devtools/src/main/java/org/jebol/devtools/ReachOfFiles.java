package org.jebol.devtools;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

public enum ReachOfFiles {
    OWN,
    MACHINE;

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ReachOfFiles> named(String word) {
        return Arrays.stream(values()).filter(reach -> reach.word().equals(word)).findFirst();
    }

    public static String listed() {
        return Arrays.stream(values()).map(ReachOfFiles::word).collect(Collectors.joining(", "));
    }
}
