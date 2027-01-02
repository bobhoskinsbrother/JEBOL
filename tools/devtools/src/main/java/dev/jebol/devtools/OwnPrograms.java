package dev.jebol.devtools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

final class OwnPrograms implements Programs {

    @Override
    public Outcome run(List<String> command, Path in, Map<String, String> added) {
        ProcessBuilder starting = new ProcessBuilder(asThisSystemTakes(command)).directory(in.toFile()).redirectErrorStream(true);
        starting.environment().putAll(added);
        try {
            Process started = starting.start();
            started.getOutputStream().close();
            String output = new String(started.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return new Outcome(waitFor(started), output);
        } catch (IOException unstarted) {
            throw new UncheckedIOException(unstarted);
        }
    }

    @Override
    public int runAttached(List<String> command, Path in) {
        try {
            Process started = new ProcessBuilder(asThisSystemTakes(command)).directory(in.toFile()).inheritIO().start();
            AtomicBoolean stopping = new AtomicBoolean();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                stopping.set(true);
                started.destroy();
                waitFor(started);
            }));
            int status = waitFor(started);
            return stopping.get() ? 0 : status;
        } catch (IOException unstarted) {
            throw new UncheckedIOException(unstarted);
        }
    }

    private static List<String> asThisSystemTakes(List<String> command) {
        if (Platform.runningHere() != Platform.WINDOWS) {
            return command;
        }
        return command.stream().map(each -> new WindowsArgument(each).write()).toList();
    }

    private static int waitFor(Process started) {
        try {
            return started.waitFor();
        } catch (InterruptedException interrupted) {
            started.destroy();
            Thread.currentThread().interrupt();
            throw new PackagingRefused("stopped before " + started.info().command().orElse("a program") + " had ended");
        }
    }
}
