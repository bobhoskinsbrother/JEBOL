package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

final class Debuggee {

    record Stop(String reason, Optional<String> text) {
    }

    private static final int MOST_KEPT = 20_000;
    private static final String CUT = "(what was printed before this is left out)\n";

    private final StringBuilder unread = new StringBuilder();
    private boolean isCut;
    private int run;
    private Optional<Stop> stop = Optional.empty();
    private Optional<String> ending = Optional.empty();
    private boolean waits;
    private boolean isLost;

    synchronized void hear(String event, Message body) {
        switch (event) {
            case "output" -> keep(body.text("output").orElse(""));
            case "stopped" -> stopFor(new Stop(body.text("reason").orElse(""),
                    body.text("text").filter(text -> !text.isBlank())));
            case "continued" -> stop = Optional.empty();
            case "runWaits" -> waits = true;
            case "runBegan" -> beginRun(body.number("run").orElse(run + 1));
            case "runEnded" -> endRun(body.text("ending").orElse(""));
            default -> {
                return;
            }
        }
        notifyAll();
    }

    synchronized void joinRun(Message copy) {
        if (copy.isSet("hasBegun")) {
            run = Math.max(run, copy.number("run").orElse(0));
            notifyAll();
        }
    }

    private void keep(String printed) {
        unread.append(printed);
        if (unread.length() > MOST_KEPT) {
            unread.delete(0, unread.length() - MOST_KEPT);
            isCut = true;
        }
    }

    private void stopFor(Stop why) {
        stop = Optional.of(why);
        waits = false;
    }

    private void beginRun(int number) {
        run = number;
        waits = false;
        forgetPrinted();
        stop = Optional.empty();
        ending = Optional.empty();
    }

    private void endRun(String how) {
        stop = Optional.empty();
        ending = Optional.of(how);
    }

    synchronized void tellLost() {
        isLost = true;
        stop = Optional.empty();
        notifyAll();
    }

    synchronized void willGoOn() {
        stop = Optional.empty();
    }

    synchronized int run() {
        return run;
    }

    synchronized Optional<Stop> stop() {
        return stop;
    }

    synchronized Optional<String> ending() {
        return ending.or(() -> isLost ? Optional.of("The app's process has ended.") : Optional.empty());
    }

    synchronized String takePrinted() {
        String taken = (isCut ? CUT : "") + unread;
        forgetPrinted();
        return taken;
    }

    private void forgetPrinted() {
        unread.setLength(0);
        isCut = false;
    }

    synchronized void putBack(String taken) {
        unread.insert(0, taken);
    }

    synchronized boolean awaitRun(int wanted, Duration longest) {
        return await(() -> run >= wanted || isLost, longest);
    }

    synchronized boolean awaitNews(Optional<String> printed, Duration longest) {
        return await(() -> stop.isPresent() || ending.isPresent() || isLost
                || printed.map(text -> unread.indexOf(text) >= 0).orElse(waits), longest);
    }

    synchronized boolean awaitStop(Duration longest) {
        return await(() -> stop.isPresent() || ending.isPresent() || isLost, longest) && stop.isPresent();
    }

    synchronized boolean awaitAnswer(CompletableFuture<?> answer, int inRun, Duration longest) {
        return await(() -> answer.isDone() || run != inRun || stop.isPresent() || ending.isPresent() || isLost, longest);
    }

    synchronized void wake() {
        notifyAll();
    }

    synchronized boolean waits() {
        return waits;
    }

    synchronized boolean isLost() {
        return isLost;
    }

    synchronized void learnEnding(int ended, Optional<String> how) {
        if (ended == run) {
            ending = ending.or(() -> how);
        }
    }

    private boolean await(BooleanSupplier hasCome, Duration longest) {
        long until = System.nanoTime() + longest.toNanos();
        while (!hasCome.getAsBoolean()) {
            long left = (until - System.nanoTime()) / 1_000_000;
            if (left <= 0) {
                return false;
            }
            waitAtMost(left);
        }
        return true;
    }

    private void waitAtMost(long milliseconds) {
        try {
            wait(milliseconds);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new ToolFailed("cancelled");
        }
    }
}
