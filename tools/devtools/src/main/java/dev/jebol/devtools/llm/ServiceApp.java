package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;
import dev.jebol.devtools.llm.AppInHand.Wait;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static dev.jebol.devtools.llm.LocalService.field;
import static dev.jebol.devtools.llm.LocalService.quote;

record ServiceApp(LocalService connection) {

    String run(Message options, Wait wait) {
        String place = options.text("place").map(word -> " place " + (word.equals("here") ? "window" : word)).orElse("");
        List<Value> answer = connection.ask("run-app or-join" + place + textOption(options, "device", "device")
                + options.text("stop_at_errors").map(word -> " pause-on-errors " + word).orElse("")
                + standingOptions(wait), wait.longest());
        boolean ownsRun = field(answer, "owned", LogicValue.class).map(LogicValue::truth).orElse(false);
        boolean running = field(answer, "app-state", AnyBlockValue.class).map(AnyBlockValue::remaining)
                .filter(state -> !state.isEmpty()).map(state -> Molder.mold(state.getFirst()))
                .filter(state -> !List.of("idle", "ended", "failed").contains(state)).isPresent();
        return (running && !ownsRun ? "The app was already running.\n\n" : "") + describeStatus(answer);
    }

    String check(Wait wait) {
        return describeStatus(connection.ask("get-app-status" + standingOptions(wait), wait.longest()));
    }

    String stop() {
        List<Value> answer = connection.ask("stop-app if-started");
        return answer.size() > 2 ? "The app goes on, because another client started it. Each saved change starts it again."
                : "The app is stopped.";
    }

    String resume(String how, Wait wait) {
        String request = switch (how) {
            case "on" -> "resume";
            case "into" -> "step-into";
            case "over" -> "step-over";
            case "out" -> "step-out";
            case "pause" -> "pause";
            default -> throw new ToolFailed("unknown debugger action " + how);
        };
        return describeStatus(connection.ask(request + standingOptions(wait), wait.longest()));
    }

    private static String standingOptions(Wait wait) {
        return " with-run timeout " + wait.longest().toSeconds()
                + wait.until().map(text -> " until-output " + quote(text)).orElse("");
    }

    private static String describeStatus(List<Value> answer) {
        List<Value> state = required(answer, "app-state", AnyBlockValue.class).remaining();
        String where = Molder.mold(state.getFirst());
        List<String> report = new ArrayList<>();
        required(answer, "load-problems", AnyBlockValue.class).remaining().stream().map(ServiceApp::block)
                .filter(problem -> !problem.isEmpty()).map(problem -> show(problem.getFirst())).forEach(report::add);
        String run = field(answer, "run", IntegerValue.class).map(value -> "Run " + value.magnitude()).orElse("The app");
        String detail = switch (where) {
            case "running" -> " is going on.";
            case "starting" -> " is starting.";
            case "paused" -> describePause(state);
            case "awaiting-browser" -> " is waiting for its browser. " + state.stream().skip(3)
                    .map(ServiceApp::show).collect(Collectors.joining(" "));
            case "ended" -> " has ended. " + show(state.getLast());
            case "failed" -> " failed. " + show(state.getLast());
            default -> " is idle.";
        };
        report.add(run + detail);
        String output = required(answer, "output", StringValue.class).text().stripTrailing();
        report.add(output.isEmpty() ? "Nothing was printed." : "Printed:\n" + output);
        return String.join("\n\n", report);
    }

    private static String describePause(List<Value> state) {
        if (state.size() >= 5 && state.get(1) instanceof FileValue file) {
            return " is stopped at " + file.text() + " line " + show(state.get(2)) + ". " + show(state.getLast());
        }
        return " is stopped. " + show(state.getLast());
    }

    String setBreakpoint(Path file, int line, Message options) {
        List<Value> answer = connection.ask("set-breakpoint " + connection.file(file) + " " + line
                + textOption(options, "condition", "condition") + textOption(options, "message", "message"));
        String prefix = LocalService.is(answer.get(2), "verified") ? "It stands at " : "It is kept at ";
        return prefix + file.getFileName() + " line " + show(answer.get(3)) + ".";
    }

    String clearBreakpoints(Optional<Path> file, Optional<Integer> line) {
        connection.ask("clear-breakpoints" + file.map(path -> " " + connection.file(path)
                + line.map(number -> " " + number).orElse("")).orElse(""));
        return "The selected breakpoints were cleared.";
    }

    String look(int call, Optional<String> value) {
        if (value.isPresent()) {
            List<Value> answer = connection.ask("inspect-value " + quote(value.get()) + " call " + call);
            return required(answer, "value", StringValue.class).text() + "\n"
                    + describeWords(required(answer, "contents", AnyBlockValue.class).remaining());
        }
        List<Value> frames = block(connection.ask("list-calls").get(2));
        if (call < 1 || call > frames.size()) {
            throw new ToolFailed("there is no call " + call + ": the calls are 1 to " + frames.size());
        }
        List<Value> frame = block(frames.get(call - 1));
        List<String> lines = sourceLines((FileValue) frame.get(2));
        int stoppedAt = Math.toIntExact(((IntegerValue) frame.get(3)).magnitude());
        String recent = IntStream.rangeClosed(Math.max(1, stoppedAt - 3), Math.min(lines.size(), stoppedAt + 3))
                .mapToObj(line -> (line == stoppedAt ? "> " : "  ") + line + " " + lines.get(line - 1))
                .collect(Collectors.joining("\n"));
        String calls = frames.stream().map(ServiceApp::block).limit(20)
                .map(each -> "  " + show(each.getFirst()) + ". " + show(each.get(1)) + ", " + location(each))
                .collect(Collectors.joining("\n"));
        List<Value> groups = block(connection.ask("list-variables " + call).get(2));
        String words = groups.stream().map(ServiceApp::block)
                .map(group -> show(group.getFirst()) + " words:\n" + describeWords(block(group.get(1))))
                .collect(Collectors.joining("\n\n"));
        return location(frame) + ":\n" + recent + "\n\nCalls, the newest first:\n" + calls + "\n\n" + words;
    }

    private List<String> sourceLines(FileValue file) {
        if (file.text().isEmpty()) {
            return List.of();
        }
        return connection.askText("read-file " + Molder.mold(file)).lines().toList();
    }

    private static String describeWords(List<Value> words) {
        return ListedWord.describe(words.stream().map(ServiceApp::block)
                .map(word -> new ListedWord(show(word.getFirst()), show(word.get(1)))).toList());
    }

    private static String location(List<Value> call) {
        return show(call.get(2)) + " line " + show(call.get(3));
    }

    String test(Optional<Path> file, Message options, Duration longest) {
        List<Value> answer = connection.ask("run-tests with-results timeout " + longest.toSeconds()
                + file.map(path -> " file " + connection.file(path)).orElse("") + textOption(options, "name", "name"), longest);
        String counts = required(answer, "passed", IntegerValue.class).magnitude() + " passed, "
                + required(answer, "failed", IntegerValue.class).magnitude() + " failed, "
                + required(answer, "skipped", IntegerValue.class).magnitude() + " skipped";
        String results = field(answer, "results", AnyBlockValue.class).stream().flatMap(block -> block.remaining().stream())
                .map(ServiceApp::block).map(ServiceApp::describeTest).collect(Collectors.joining("\n"));
        String timeRanOut = field(answer, "time-ran-out", StringValue.class).map(StringValue::text)
                .map(text -> text + "\n\n" + TestReport.HOW_TO_GIVE_MORE_TIME).orElse("");
        return Stream.of(counts, timeRanOut, results).filter(part -> !part.isEmpty()).collect(Collectors.joining("\n\n"));
    }

    String create(Path folder, Message options, List<String> platforms) {
        List<Value> answer = connection.ask("create-app " + LocalService.absoluteFile(folder)
                + textOption(options, "title", "title") + textOption(options, "id", "id") + platforms(platforms));
        if (answer.size() != 3 || !(answer.getLast() instanceof FileValue)) {
            throw new ToolFailed("the service did not return the new app's folder");
        }
        return "Wrote " + options.text("title").orElseGet(() -> folder.getFileName().toString()) + " in " + folder + ".";
    }

    String packageApp(Path folder, List<String> platforms, Duration longest) {
        List<Value> answer = connection.ask("package-app" + platforms(platforms) + " timeout " + longest.toSeconds(), longest);
        List<Value> packages = block(answer.get(2));
        List<String> paths = new ArrayList<>();
        for (int at = 0; at + 1 < packages.size(); at += 2) {
            String made = LocalService.is(packages.get(at), "web") ? "made the site in " : "made ";
            paths.add(made + folder.resolve(show(packages.get(at + 1))));
        }
        return String.join("\n", paths);
    }

    private static String platforms(List<String> platforms) {
        for (String platform : platforms) {
            if (!List.of("linux", "mac", "windows", "web", "android", "ios").contains(platform)) {
                throw new ToolFailed("unknown platform " + platform);
            }
        }
        return platforms.isEmpty() ? "" : " platforms [" + String.join(" ", platforms) + "]";
    }

    private static String describeTest(List<Value> test) {
        return (LocalService.is(test.getFirst(), "test-passed") ? "passed " : "FAILED ")
                + show(test.get(1)) + " " + Molder.mold(test.get(3))
                + (test.size() > 5 ? ": " + show(test.get(5)) : "");
    }

    private static String textOption(Message given, String key, String name) {
        return given.text(key).map(text -> " " + name + " " + quote(text)).orElse("");
    }

    private static <T extends Value> T required(List<Value> answer, String name, Class<T> type) {
        return field(answer, name, type).orElseThrow(() -> new ToolFailed("the service did not return " + name));
    }

    private static List<Value> block(Value value) {
        if (value instanceof AnyBlockValue block) {
            return block.remaining();
        }
        throw new ToolFailed("expected a block from the dev tools' service");
    }

    private static String show(Value value) {
        return switch (value) {
            case StringValue text -> text.text();
            case FileValue file -> file.text();
            case WordValue word -> word.spelling();
            default -> Molder.mold(value);
        };
    }
}
