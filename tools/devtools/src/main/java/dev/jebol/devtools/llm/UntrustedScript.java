package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;

record UntrustedScript(String source, String name, Path folder, List<String> given, Duration longest) {

    private static final String MOST_HEAP = "-Xmx512m";
    private static final Duration TO_START_AND_ANSWER = Duration.ofSeconds(20);

    String run(String java) {
        try (ScratchRuntime runtime = ScratchRuntime.make();
             StartedProcess started = StartedProcess.from(new ProcessBuilder(
                     java, MOST_HEAP, "-jar", runtime.devJar().toString(), "--confined")
                     .directory(runtime.folder().toFile()).redirectError(ProcessBuilder.Redirect.DISCARD))) {
            Message told = Message.read(exchange(started));
            told.text("failed").ifPresent(why -> {
                throw new ToolFailed(why);
            });
            return describe(told, longest);
        }
    }

    private String exchange(StartedProcess started) {
        try (OutputStream asking = started.process().getOutputStream()) {
            asking.write(Message.empty().with("source", source).with("name", name).with("folder", folder.toString())
                    .with("given", given).with("seconds", Math.toIntExact(longest.toSeconds()))
                    .write().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ended) {
            throw new ToolFailed("the script's process ended before it could run: " + ended.getMessage());
        }
        try {
            String told = started.readToEnd(longest.plus(TO_START_AND_ANSWER));
            if (told.isEmpty()) {
                throw new ToolFailed("The script's process ended without an answer: it may have used up its memory.");
            }
            return told;
        } catch (TimeoutException unanswered) {
            throw new ToolFailed("The script could not be stopped after " + AppInHand.describe(longest)
                    + ", so its process was ended. What it printed is lost.");
        }
    }

    static String describeOutcome(String outcome, String printed, List<String> requests, Duration longest) {
        String ended = switch (outcome) {
            case "quit" -> "QUIT_EARLY";
            case "halted" -> "HALTED";
            case "stopped" -> "STOPPED";
            default -> outcome.startsWith("failed ") ? "RAISED" : "PRODUCED_VALUE";
        };
        String value = ended.equals("RAISED") ? outcome.substring("failed ".length()) : outcome;
        return describe(Message.empty().with("ended", ended).with("value", value).with("printed", printed)
                .with("used", services(requests, "used ")).with("refused", services(requests, "refused ")), longest);
    }

    private static List<String> services(List<String> requests, String prefix) {
        return requests.stream().filter(request -> request.startsWith(prefix))
                .map(request -> request.substring(prefix.length())).toList();
    }

    private static String describe(Message told, Duration longest) {
        String value = told.text("value").orElse("").strip();
        String ending = switch (told.text("ended").orElse("")) {
            case "PRODUCED_VALUE" -> "It finished.\n== " + value;
            case "RAISED" -> "It failed:\n" + value;
            case "QUIT_EARLY" -> "It quit.";
            case "HALTED" -> "It halted.";
            default -> "It was stopped after " + AppInHand.describe(longest) + ".";
        };
        String printed = told.text("printed").orElse("").stripTrailing();
        return ending
                + (printed.isEmpty() ? "" : "\n\nIt printed:\n" + printed)
                + (told.isSet("cut") ? "\n(and more, which is left out)" : "")
                + "\n\n" + describeServices(told);
    }

    private static String describeServices(Message told) {
        List<String> used = told.texts("used");
        List<String> refused = told.texts("refused");
        if (used.isEmpty() && refused.isEmpty()) {
            return "It asked for nothing.";
        }
        boolean endedAtRefusal = !refused.isEmpty() && told.text("ended").orElse("").equals("RAISED");
        return ((used.isEmpty() ? "" : "It used: " + String.join(", ", used) + ".\n")
                + (refused.isEmpty() ? "" : "It was refused: " + String.join(", ", refused) + ".")
                + (endedAtRefusal ? " It may ask for more after that." : "")).strip();
    }
}
