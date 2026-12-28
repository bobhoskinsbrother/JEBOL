package dev.jebol.devtools.llm;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class AgainstRebol {

    private static final String REBOL = "Rebol 3.22.5";
    private static final String NAME_ENDS = ": ";
    private static final String DIFFERS = " differs";

    private final List<String> rebolsFunctions = readLines("rebols-functions.txt");
    private final Map<String, String> differences = readLines("differences-from-rebol.txt").stream()
            .map(line -> line.split(NAME_ENDS, 2)).collect(Collectors.toMap(line -> line[0], line -> line[1]));

    public String describeFunction(String written) {
        String name = written.toLowerCase(Locale.ROOT);
        if (differences.containsKey(name)) {
            return "It differs from " + REBOL + "'s on purpose: " + differences.get(name);
        }
        if (rebolsFunctions.contains(name)) {
            return REBOL + " has it too, and it takes the same there.";
        }
        if (rebolsFunctions.contains(name + DIFFERS)) {
            return REBOL + " has it too, but does not take the same there.";
        }
        return REBOL + " does not have it by itself: it is JEBOL's own, a module's, or the GUI's.";
    }

    Map<String, String> differences() {
        return differences;
    }

    List<String> rebolsFunctions() {
        return rebolsFunctions;
    }

    private static List<String> readLines(String resource) {
        return Resource.read(resource).lines().toList();
    }
}
