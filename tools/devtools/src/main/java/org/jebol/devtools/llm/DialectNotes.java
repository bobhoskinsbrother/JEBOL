package org.jebol.devtools.llm;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

record DialectNotes(String introduction, List<Command> commands) {

    static final List<String> NAMES = List.of("draw", "shape", "text", "effect");

    private static final String INTRODUCTION_ENDS = "---\n";
    private static final Pattern BLANK_LINE = Pattern.compile("\n\n");
    private static final Pattern COMMA = Pattern.compile(", ");
    private static final String EXAMPLE = "> ";
    private static final String INDENT = "\n    ";

    record Command(List<String> names, String description, String example) {

        private static Command read(String entry) {
            List<String> lines = entry.strip().lines().toList();
            return new Command(COMMA.splitAsStream(lines.getFirst()).toList(),
                    String.join(" ", lines.subList(1, lines.size() - 1)),
                    lines.getLast().substring(EXAMPLE.length()));
        }

        String describe(Map<String, String> types) {
            String taken = types.getOrDefault(names.getFirst(), "");
            return (String.join(", ", names) + ": " + (taken.isEmpty() ? "takes nothing" : taken))
                    + INDENT + description + INDENT + "e.g. " + example;
        }
    }

    static DialectNotes read(String dialect) {
        String[] parts = readResource("dialects/" + dialect + ".txt").split(INTRODUCTION_ENDS, 2);
        return new DialectNotes(parts[0].strip(), parts.length == 1 ? List.of()
                : BLANK_LINE.splitAsStream(parts[1].strip()).map(Command::read).toList());
    }

    String describe(Map<String, String> types) {
        return introduction + commands.stream().map(command -> "\n\n" + command.describe(types))
                .collect(Collectors.joining());
    }

    String describeCommand(String name, Map<String, String> types) {
        return commands.stream().filter(command -> command.names().contains(name)).findFirst()
                .map(command -> command.describe(types))
                .orElseThrow(() -> new ToolFailed("it has no command " + name + ". It has "
                        + commands.stream().flatMap(command -> command.names().stream())
                                .collect(Collectors.joining(", "))));
    }

    private static String readResource(String name) {
        try (InputStream carried = DialectNotes.class.getResourceAsStream(name)) {
            return new String(carried.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    static Map<String, String> readTypes(String printed) {
        return Arrays.stream(printed.split("\n")).map(String::strip).filter(line -> line.matches("\\S+ \\[.*]"))
                .collect(Collectors.toMap(line -> line.substring(0, line.indexOf(' ')),
                        line -> line.substring(line.indexOf('[') + 1, line.length() - 1).strip()));
    }
}
