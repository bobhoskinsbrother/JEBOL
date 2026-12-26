package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeoutException;

final class AskingSession implements AutoCloseable {

    private static final String SCRIPT = "asking.reb";
    private static final String NOTHING_TO_RUN = """
            Rebol [title: "Asking"]
            none
            """;
    private static final Duration LONGEST_START = Duration.ofSeconds(60);

    private final ScratchRuntime runtime = ScratchRuntime.make();
    private final StartedProcess started;
    private final Debuggee debuggee = new Debuggee();
    private final DebuggerLine line;

    AskingSession(String java, Path folder, String... switches) {
        started = StartedProcess.from(new ProcessBuilder(
                List.of(java, "-jar", runtime.devJar().toString(), "--debug"))
                .directory(folder.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD));
        line = new DebuggerLine(started.process().getInputStream(), started.process().getOutputStream(), debuggee);
        try {
            line.ask("initialize", Message.empty().with("clientID", "jebol-mcp").with("linesStartAt1", true));
            line.ask("launch", Message.empty().with("program", writeScript().toString())
                    .with("cwd", folder.toString()).with("switches", List.of(switches)).with("stopOnEntry", true));
            line.ask("configurationDone");
            debuggee.awaitNews(Optional.empty(), LONGEST_START);
            if (debuggee.stop().isEmpty()) {
                throw new ToolFailed("the session did not start: " + debuggee.takePrinted());
            }
        } catch (ToolFailed notStarted) {
            close();
            throw notStarted;
        }
    }

    private Path writeScript() {
        try {
            return Files.writeString(runtime.folder().resolve(SCRIPT), NOTHING_TO_RUN);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    boolean isAlive() {
        return !debuggee.isLost();
    }

    String evaluate(String source, Duration longest) {
        try {
            return new EvaluatedCode(line, debuggee).run(source, 1, longest);
        } catch (TimeoutException unfinished) {
            close();
            throw new ToolFailed(debuggee.takePrinted() + "The code did not finish in " + AppInHand.describe(longest)
                    + ", so the session was ended, and the words defined in it are gone."
                    + " The next evaluate begins another.");
        }
    }

    @Override
    public void close() {
        started.close();
        debuggee.tellLost();
        runtime.close();
    }
}
