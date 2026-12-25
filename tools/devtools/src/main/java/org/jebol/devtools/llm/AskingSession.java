package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;
import org.jebol.devtools.Carried;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

final class AskingSession implements AutoCloseable {

    private static final String DEV_JAR = "jebol-dev.jar";
    private static final String SCRIPT = "asking.reb";
    private static final String NOTHING_TO_RUN = """
            Rebol [title: "Asking"]
            none
            """;
    private static final Duration LONGEST_START = Duration.ofSeconds(60);

    private final Path scratch;
    private final StartedProcess started;
    private final Debuggee debuggee = new Debuggee();
    private final DebuggerLine line;

    AskingSession(String java, Path folder) {
        scratch = makeScratch();
        started = StartedProcess.from(new ProcessBuilder(
                List.of(java, "-jar", scratch.resolve(DEV_JAR).toString(), "--debug"))
                .directory(folder.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD));
        line = new DebuggerLine(started.process().getInputStream(), started.process().getOutputStream(), debuggee);
        try {
            line.ask("initialize", Message.empty().with("clientID", "jebol-mcp").with("linesStartAt1", true));
            line.ask("launch", Message.empty().with("program", scratch.resolve(SCRIPT).toString())
                    .with("cwd", folder.toString()).with("stopOnEntry", true));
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

    private static Path makeScratch() {
        try {
            Path folder = Files.createTempDirectory("jebol-asking");
            Carried.copy("runtime/desktop/" + DEV_JAR, folder.resolve(DEV_JAR));
            Carried.copy("runtime/desktop/jebol-full.jar", folder.resolve("jebol-full.jar"));
            Files.writeString(folder.resolve(SCRIPT), NOTHING_TO_RUN);
            return folder;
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
        deleteScratch();
    }

    private void deleteScratch() {
        try (Stream<Path> files = Files.walk(scratch)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException leftForTheSystem) {
            scratch.toFile().deleteOnExit();
        }
    }
}
