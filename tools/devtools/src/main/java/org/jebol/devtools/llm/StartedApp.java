package org.jebol.devtools.llm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class StartedApp implements AppsProcess {

    private static final Pattern DEBUGGING = Pattern.compile("Debugging at 127\\.0\\.0\\.1:(\\d+)\\.");
    private static final String SERVED_AT = "http://127.0.0.1:";
    private static final int MOST_KEPT = 20_000;

    private final StartedProcess started;
    private final CompletableFuture<Integer> port = new CompletableFuture<>();
    private final CompletableFuture<Void> neverStarted = new CompletableFuture<>();
    private volatile String address = "";

    private StartedApp(StartedProcess started) {
        this.started = started;
    }

    static StartedApp from(List<String> command, Path folder) {
        StartedApp app = new StartedApp(StartedProcess.from(
                new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true)));
        Thread.ofPlatform().daemon().name("jebol-app-said").start(app::readWhatStartingSaid);
        return app;
    }

    private void readWhatStartingSaid() {
        StringBuilder said = new StringBuilder();
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(started.process().getInputStream(), StandardCharsets.UTF_8))) {
            for (String each = lines.readLine(); each != null; each = lines.readLine()) {
                Matcher debugging = DEBUGGING.matcher(each);
                if (debugging.matches()) {
                    port.complete(Integer.parseInt(debugging.group(1)));
                } else if (each.startsWith(SERVED_AT)) {
                    address = each.strip();
                } else if (said.length() < MOST_KEPT) {
                    said.append(each).append('\n');
                }
            }
        } catch (IOException closed) {
            said.append(closed.getMessage());
        }
        ToolFailed why = new ToolFailed("the app was not started:\n" + said.toString().strip());
        port.completeExceptionally(why);
        neverStarted.completeExceptionally(why);
    }

    @Override
    public int awaitPort() {
        return awaitOrFail(port);
    }

    @Override
    public String address() {
        return address;
    }

    @Override
    public void requireStarted() {
        awaitOrFail(neverStarted);
    }

    private static <T> T awaitOrFail(CompletableFuture<T> awaited) {
        try {
            return awaited.join();
        } catch (CompletionException notStarted) {
            throw new ToolFailed(notStarted.getCause().getMessage());
        }
    }

    @Override
    public boolean isOurs() {
        return true;
    }

    @Override
    public void close() {
        started.close();
    }
}
