package org.jebol.dev;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class AppInSimulator implements AutoCloseable {

    private static final String HAS_QUIT = "The app has quit. It is opened again when a file is saved.";
    private static final String UNKNOWN = "";

    private final DeviceTool simctl;
    private final OpenSimulator simulator;
    private final String identity;
    private final Runnable tellToStartAgain;
    private final Runnable whenQuit;
    private final Pattern processLine;
    private boolean isOpen = true;
    private boolean isClosed;
    private String processInFront = UNKNOWN;
    private String processEnded = UNKNOWN;

    AppInSimulator(DeviceTool simctl, OpenSimulator simulator, String identity, Runnable tellToStartAgain,
                   Runnable whenQuit) {
        this.whenQuit = whenQuit;
        this.simctl = simctl;
        this.simulator = simulator;
        this.identity = identity;
        this.tellToStartAgain = tellToStartAgain;
        this.processLine = Pattern.compile(Pattern.quote(identity) + ": \\d+");
    }

    String describe() {
        return simulator.name();
    }

    void install(Path made) {
        try {
            simctl.run(List.of("install", simulator.identifier(), made.toString()));
        } catch (ToolRefused refused) {
            throw new ToolRefused(made + " was not installed in " + describe() + ": " + refused.getMessage());
        }
    }

    void runUntilClosed(Consumer<String> say) {
        while (awaitStart()) {
            openAndListen(say);
            if (stopAfterQuit()) {
                whenQuit.run();
                say.accept(HAS_QUIT);
            }
        }
    }

    void startAgain() {
        tellToStartAgain.run();
        if (!reopenAfterQuit()) {
            noteInFront(readProcess(simctl.run(List.of("launch", simulator.identifier(), identity))));
        }
    }

    private String readProcess(String said) {
        return said.lines().filter(this::namesProcess).findFirst().orElse(UNKNOWN);
    }

    private boolean namesProcess(String line) {
        return processLine.matcher(line).matches();
    }

    @Override
    public void close() {
        synchronized (this) {
            isClosed = true;
            notifyAll();
        }
        simctl.close();
    }

    private void openAndListen(Consumer<String> say) {
        try {
            simctl.follow(List.of("launch", "--console", "--terminate-running-process",
                    simulator.identifier(), identity), line -> {
                if (namesProcess(line)) {
                    noteEnded(line);
                } else {
                    say.accept(line);
                }
            });
        } catch (ToolRefused refused) {
            if (!hasClosed()) {
                throw refused;
            }
        }
    }

    private synchronized void noteEnded(String process) {
        processEnded = process;
    }

    private synchronized void noteInFront(String process) {
        processInFront = process;
        if (!isOpen && wasOpenedAnew()) {
            reopenAfterQuit();
        }
    }

    private boolean wasOpenedAnew() {
        return !processInFront.equals(UNKNOWN) && !processEnded.equals(UNKNOWN) && !processInFront.equals(processEnded);
    }

    private synchronized boolean reopenAfterQuit() {
        if (isOpen) {
            return false;
        }
        isOpen = true;
        notifyAll();
        return true;
    }

    private synchronized boolean awaitStart() {
        try {
            while (!isOpen && !isClosed) {
                wait();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            isClosed = true;
        }
        processInFront = UNKNOWN;
        processEnded = UNKNOWN;
        return !isClosed;
    }

    private synchronized boolean stopAfterQuit() {
        isOpen = wasOpenedAnew();
        return !isOpen && !isClosed;
    }

    private synchronized boolean hasClosed() {
        return isClosed;
    }
}
