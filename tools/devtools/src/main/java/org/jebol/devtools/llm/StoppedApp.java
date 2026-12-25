package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class StoppedApp {

    private static final int LINES_ROUND = 3;
    private static final int MOST_WORDS = 40;
    private static final int MOST_CALLS = 20;
    private static final int LONGEST_VALUE = 120;
    private static final String SCRIPT = "Script";
    private static final Pattern BETWEEN_WORDS = Pattern.compile("[\\s\\[\\](){}\"/:;'<>,@#$%^]+");

    private final DebuggerLine line;
    private final Path folder;

    StoppedApp(DebuggerLine line, Path folder) {
        this.line = line;
        this.folder = folder;
    }

    private List<Message> listCalls() {
        return line.ask("stackTrace", Message.empty().with("threadId", 1)).parts("stackFrames");
    }

    boolean hasCalls() {
        return !listCalls().isEmpty();
    }

    Optional<String> describePlace() {
        return listCalls().stream().findFirst().map(this::describePlace);
    }

    private String describePlace(Message call) {
        return nameFile(call) + " line " + lineOf(call);
    }

    private static int lineOf(Message call) {
        return call.number("line").orElse(0);
    }

    private String nameFile(Message call) {
        Path path = Path.of(call.part("source").text("path").orElse(""));
        return path.startsWith(folder) ? folder.relativize(path).toString() : path.toString();
    }

    String describe(int chosen) {
        List<Message> calls = listCalls();
        if (chosen < 1 || chosen > calls.size()) {
            throw new ToolFailed("there is no call " + chosen + ": the calls are 1 to " + calls.size());
        }
        Message call = calls.get(chosen - 1);
        List<String> parts = new ArrayList<>();
        parts.add(describePlace(call) + ":\n" + readLinesRound(call));
        parts.add("Calls, the newest first:\n" + listCalls(calls));
        parts.add(describeWords(chosen, listWordsNamedIn(call)));
        return String.join("\n\n", parts);
    }

    private static Set<String> listWordsNamedIn(Message call) {
        return BETWEEN_WORDS.splitAsStream(String.join("\n", readLines(call)))
                .map(String::toLowerCase).collect(Collectors.toSet());
    }

    private static List<String> readLines(Message call) {
        try {
            return Files.readString(Path.of(call.part("source").text("path").orElse("")), StandardCharsets.UTF_8)
                    .lines().toList();
        } catch (IOException | RuntimeException unreadable) {
            return List.of();
        }
    }

    private String listCalls(List<Message> calls) {
        String listed = IntStream.range(0, Math.min(MOST_CALLS, calls.size()))
                .mapToObj(at -> "  " + (at + 1) + ". " + calls.get(at).text("name").orElse("") + ", "
                        + describePlace(calls.get(at)))
                .collect(Collectors.joining("\n"));
        return calls.size() > MOST_CALLS ? listed + "\n  and " + (calls.size() - MOST_CALLS) + " more" : listed;
    }

    private static String readLinesRound(Message call) {
        List<String> lines = readLines(call);
        if (lines.isEmpty()) {
            return "  (the file cannot be read)";
        }
        int stoppedAt = lineOf(call);
        List<String> shown = new ArrayList<>();
        for (int at = Math.max(1, stoppedAt - LINES_ROUND); at <= Math.min(lines.size(), stoppedAt + LINES_ROUND); at++) {
            shown.add((at == stoppedAt ? "> " : "  ") + at + " " + lines.get(at - 1));
        }
        return String.join("\n", shown);
    }

    private String describeWords(int call, Set<String> named) {
        return line.ask("scopes", Message.empty().with("frameId", call)).parts("scopes").stream()
                .map(scope -> describeScope(scope, named)).collect(Collectors.joining("\n\n"));
    }

    private String describeScope(Message scope, Set<String> named) {
        String name = scope.text("name").orElse("");
        List<Message> words = readParts(scope.number("variablesReference").orElse(0));
        if (!name.equals(SCRIPT)) {
            return name + " words:\n" + listParts(words);
        }
        return "Script words that this file names:\n" + listParts(words.stream()
                .filter(word -> named.contains(word.text("name").orElse("").toLowerCase())).toList());
    }

    private List<Message> readParts(int reference) {
        return line.ask("variables", Message.empty().with("variablesReference", reference)).parts("variables");
    }

    private static String listParts(List<Message> parts) {
        String listed = parts.stream().limit(MOST_WORDS)
                .map(part -> "  " + part.text("name").orElse("") + " = " + cutShort(part.text("value").orElse("")))
                .collect(Collectors.joining("\n"));
        return parts.size() > MOST_WORDS ? listed + "\n  and " + (parts.size() - MOST_WORDS) + " more" : listed;
    }

    private static String cutShort(String value) {
        return value.length() > LONGEST_VALUE ? value.substring(0, LONGEST_VALUE) + "..." : value;
    }

    String describeValue(String source, int call) {
        Message value = line.ask("evaluate", Message.empty()
                .with("expression", source).with("frameId", call).with("context", "watch"));
        int parts = value.number("variablesReference").orElse(0);
        return EvaluatedCode.describeValue(value) + (parts == 0 ? "" : "\n\nInside it:\n" + listParts(readParts(parts)));
    }
}
