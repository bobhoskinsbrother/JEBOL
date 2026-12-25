package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

record UntrustedScript(String source, String name, Path folder, List<String> given, Duration longest) {

    private static final String MOST_HEAP = "-Xmx512m";
    private static final Duration TO_START_AND_ANSWER = Duration.ofSeconds(20);

    String run(String java) {
        try (ScratchRuntime runtime = ScratchRuntime.make();
             StartedProcess started = StartedProcess.from(new ProcessBuilder(
                     java, MOST_HEAP, "-jar", runtime.devJar().toString(), "--confined")
                     .directory(runtime.folder().toFile()).redirectError(ProcessBuilder.Redirect.DISCARD))) {
            Message told = Message.read(exchange(started.process()));
            told.text("failed").ifPresent(why -> {
                throw new ToolFailed(why);
            });
            return describe(told);
        }
    }

    private String exchange(Process process) {
        CompletableFuture<String> answer = CompletableFuture.supplyAsync(() -> readAll(process));
        try (OutputStream asking = process.getOutputStream()) {
            asking.write(Message.empty().with("source", source).with("name", name).with("folder", folder.toString())
                    .with("given", given).with("seconds", Math.toIntExact(longest.toSeconds()))
                    .write().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ended) {
            throw new ToolFailed("the script's process ended before it could run: " + ended.getMessage());
        }
        try {
            String told = answer.orTimeout(longest.plus(TO_START_AND_ANSWER).toMillis(), TimeUnit.MILLISECONDS).join();
            if (told.isEmpty()) {
                throw new ToolFailed("The script's process ended without an answer: it may have used up its memory.");
            }
            return told;
        } catch (CompletionException unanswered) {
            throw new ToolFailed(unanswered.getCause() instanceof TimeoutException
                    ? "The script could not be stopped after " + AppInHand.describe(longest)
                            + ", so its process was ended. What it printed is lost."
                    : "The script's process could not be read: " + unanswered.getCause().getMessage());
        }
    }

    private static String readAll(Process process) {
        try {
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return "";
        }
    }

    private String describe(Message told) {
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
