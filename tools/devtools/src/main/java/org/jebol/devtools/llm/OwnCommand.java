package org.jebol.devtools.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

record OwnCommand(List<String> ourselves, Path here) {

    String run(List<String> words, Duration longest) {
        List<String> command = Stream.concat(ourselves.stream(), words.stream()).toList();
        try (StartedProcess started = StartedProcess.from(new ProcessBuilder(command)
                .directory(here.toFile()).redirectErrorStream(true))) {
            started.process().getOutputStream().close();
            String said = started.readToEnd(longest).strip();
            if (started.process().onExit().join().exitValue() != 0) {
                throw new ToolFailed(said);
            }
            return said;
        } catch (TimeoutException unfinished) {
            throw new ToolFailed(words.getFirst() + " did not finish in " + AppInHand.describe(longest)
                    + ", so it was stopped. Give wait to let it take longer.");
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        }
    }
}
