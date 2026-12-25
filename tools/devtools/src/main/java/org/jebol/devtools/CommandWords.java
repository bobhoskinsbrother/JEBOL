package org.jebol.devtools;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

record CommandWords(Set<String> switches, Map<String, String> values, Optional<String> folder) {

    static CommandWords read(List<String> words, Set<String> switchesKnown, Set<String> valuesKnown) {
        Set<String> switches = new HashSet<>();
        Map<String, String> values = new HashMap<>();
        Optional<String> folder = Optional.empty();
        int at = 0;
        while (at < words.size()) {
            String word = words.get(at++);
            int equals = word.indexOf('=');
            String name = equals < 0 ? word : word.substring(0, equals);
            if (switchesKnown.contains(word)) {
                switches.add(word);
            } else if (valuesKnown.contains(name) && equals >= 0) {
                values.put(name, word.substring(equals + 1));
            } else if (valuesKnown.contains(name) && at < words.size()) {
                values.put(name, words.get(at++));
            } else if (valuesKnown.contains(name)) {
                throw new PackagingRefused(name + " needs a value after it");
            } else if (word.startsWith("--")) {
                throw new PackagingRefused("there is no " + word + " here\n" + DevtoolsCommand.USAGE);
            } else if (folder.isPresent()) {
                throw new PackagingRefused("one folder at a time, and " + folder.get() + " and " + word
                        + " are two; put quotes round a name with spaces");
            } else {
                folder = Optional.of(word);
            }
        }
        return new CommandWords(Set.copyOf(switches), Collections.unmodifiableMap(values), folder);
    }

    boolean has(String name) {
        return switches.contains(name);
    }

    Optional<String> valueOf(String name) {
        return Optional.ofNullable(values.get(name));
    }
}
