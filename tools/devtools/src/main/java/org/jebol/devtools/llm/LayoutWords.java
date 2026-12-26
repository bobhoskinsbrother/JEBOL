package org.jebol.devtools.llm;

import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

record LayoutWords(List<Told> words) {

    private static final Pattern TOLD = Pattern.compile("^layout (style|action|other) (\\S+) \\[(.*?)] (.*)$",
            Pattern.MULTILINE);

    record Told(String kind, String name, String types, String help) {

        private static Told read(MatchResult found) {
            return new Told(found.group(1), found.group(2), found.group(3), found.group(4).strip());
        }

        private String describe() {
            return name + ": " + (types.isEmpty() ? "takes nothing" : types) + (help.isEmpty() ? "" : ". " + help);
        }
    }

    static LayoutWords read(String printed) {
        return new LayoutWords(TOLD.matcher(printed.replace("\r", "")).results().map(Told::read).toList());
    }

    String describe(DialectNotes notes) {
        return notes.describe(listTypes()) + "\n\nThe styles, and what each takes:\n" + list("style")
                + "\n\nThe actions, which come after a style:\n" + list("action");
    }

    String describeCommand(String name, DialectNotes notes) {
        return words.stream().filter(word -> word.name().equals(name) && !word.kind().equals("other")).findFirst()
                .map(word -> "The " + word.kind() + " " + word.describe())
                .orElseGet(() -> notes.commands().stream().anyMatch(command -> command.names().contains(name))
                        ? notes.describeCommand(name, listTypes()) : refuse(name));
    }

    private String refuse(String name) {
        throw new ToolFailed("a layout has no style or action " + name + ". It has "
                + words.stream().map(Told::name).collect(Collectors.joining(", ")));
    }

    private Map<String, String> listTypes() {
        return words.stream().collect(Collectors.toMap(Told::name, Told::types));
    }

    private String list(String kind) {
        return words.stream().filter(word -> word.kind().equals(kind)).map(word -> "  " + word.describe())
                .collect(Collectors.joining("\n"));
    }
}
