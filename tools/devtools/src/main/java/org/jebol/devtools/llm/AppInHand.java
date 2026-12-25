package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AppInHand implements AutoCloseable {

    record Wait(Optional<String> until, Duration longest) {
    }

    static final class NotOpen extends ToolFailed {

        private static final long serialVersionUID = 1L;

        private NotOpen(String why) {
            super(why);
        }
    }

    private static final Pattern DEBUGGING = Pattern.compile("Debugging at 127\\.0\\.0\\.1:(\\d+)\\.");
    private static final String SERVED_AT = "http://127.0.0.1:";
    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final Duration LONGEST_PAUSE = Duration.ofSeconds(10);
    private static final Duration LONGEST_SETTLING = Duration.ofSeconds(10);
    private static final int NEWEST_CALL = 1;
    private static final String PAUSE = "pause";
    private static final String EVERY = "every";
    private static final String UNCAUGHT = "uncaught";
    private static final Map<String, String> WAYS_ON =
            Map.of("on", "continue", "over", "next", "into", "stepIn", "out", "stepOut");
    private static final Map<String, String> REASONS = Map.of("breakpoint", "by a breakpoint", "step", "by a step",
            "pause", "because it was paused", "exception", "by an error", "entry", "at its start");

    private final Path folder;
    private final StartedProcess started;
    private final PlaceOfApp place;
    private final CompletableFuture<Integer> port = new CompletableFuture<>();
    private final CompletableFuture<Void> neverStarted = new CompletableFuture<>();
    private final Debuggee debuggee = new Debuggee();
    private final Socket connection;
    private final DebuggerLine line;
    private final StoppedApp stopped;
    private final AppUser user;
    private volatile String address = "";
    private volatile String errorsToStopAt = "";

    AppInHand(List<String> command, Path folder, PlaceOfApp place) {
        this.folder = folder;
        this.place = place;
        this.started = StartedProcess.from(
                new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true));
        try {
            Thread.ofPlatform().daemon().name("jebol-app-said").start(this::readWhatStartingSaid);
            this.connection = new Socket(InetAddress.getByAddress(LOOPBACK), awaitPort());
            this.connection.setTcpNoDelay(true);
            this.line = new DebuggerLine(connection.getInputStream(), connection.getOutputStream(), debuggee);
            this.stopped = new StoppedApp(line, folder);
            this.user = new AppUser(line, debuggee);
        } catch (IOException unreachable) {
            started.close();
            throw new ToolFailed("the app's debugger cannot be reached: " + unreachable.getMessage());
        } catch (ToolFailed notStarted) {
            started.close();
            throw notStarted;
        }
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
                } else if (debuggee.run() == 0) {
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

    private int awaitPort() {
        return awaitOrFail(port);
    }

    private static <T> T awaitOrFail(CompletableFuture<T> awaited) {
        try {
            return awaited.join();
        } catch (CompletionException notStarted) {
            throw new ToolFailed(notStarted.getCause().getMessage());
        }
    }

    Path folder() {
        return folder;
    }

    String begin(Collection<AskedBreakpoint> breakpoints, String errorsToStopAt, Wait wait) {
        line.ask("initialize", Message.empty().with("clientID", "jebol-mcp").with("linesStartAt1", true));
        line.ask("attach");
        breakpoints.stream().map(AskedBreakpoint::file).distinct()
                .forEach(file -> setBreakpoints(file, breakpoints));
        this.errorsToStopAt = errorsToStopAt;
        stopAtErrors(errorsToStopAt);
        Message copy = line.ask("checkFiles");
        line.ask("configurationDone");
        return awaitsItsUser(copy) ? describeNotOpen(copy.texts("problems")) : check(wait);
    }

    private boolean awaitsItsUser(Message copy) {
        return place.isOpenedByUser() && !copy.isSet("isOpen");
    }

    private String describeNotOpen(List<String> problems) {
        List<String> parts = new ArrayList<>(problems);
        parts.add("The app is not open in a browser. Open " + address
                + " in one to run it. It stays there, and each saved change shows in it.");
        return String.join("\n\n", parts);
    }

    <T> T stoppingOnlyAtUncaughtErrors(Supplier<T> work) {
        if (!errorsToStopAt.equals(EVERY)) {
            return work.get();
        }
        stopAtErrors(UNCAUGHT);
        try {
            return work.get();
        } finally {
            if (!debuggee.isLost()) {
                stopAtErrors(EVERY);
            }
        }
    }

    private void stopAtErrors(String which) {
        line.ask("setExceptionBreakpoints", Message.empty().with("filters", switch (which) {
            case EVERY -> List.of(EVERY);
            case "none" -> List.of();
            default -> List.of(UNCAUGHT);
        }));
    }

    List<Message> setBreakpoints(Path file, Collection<AskedBreakpoint> all) {
        return line.ask("setBreakpoints", Message.empty()
                .with("source", Message.empty().with("path", file.toString()))
                .with("breakpoints", all.stream().filter(each -> each.file().equals(file))
                        .map(AskedBreakpoint::describe).toList())).parts("breakpoints");
    }

    String check(Wait wait) {
        try {
            return describe(catchUp(wait));
        } catch (NotOpen awaitsUser) {
            return awaitsUser.getMessage();
        }
    }

    List<String> catchUp(Wait wait) {
        if (debuggee.isLost()) {
            requireItStarted();
            return List.of();
        }
        Message copy = line.ask("checkFiles");
        int wanted = copy.number("run").orElse(0);
        if (awaitsItsUser(copy) && !isOpenedWithin(wait.longest(), copy)) {
            throw new NotOpen(describeNotOpen(copy.texts("problems")));
        }
        if (!debuggee.awaitRun(wanted, place.longestStart())) {
            throw new ToolFailed("the app has not started in " + describe(place.longestStart())
                    + ". stop_app ends it.");
        }
        requireItStarted();
        debuggee.learnEnding(wanted, copy.text("ending"));
        debuggee.awaitNews(wait.until(), wait.longest());
        return copy.texts("problems");
    }

    void startAfresh() {
        int before = debuggee.run();
        line.ask("restart");
        if (!debuggee.awaitRun(before + 1, place.longestStart())) {
            throw new ToolFailed("the app has not started again in " + describe(place.longestStart()));
        }
        debuggee.awaitNews(Optional.empty(), LONGEST_SETTLING);
    }

    int run() {
        return debuggee.run();
    }

    AppUser user() {
        return user;
    }

    <T> T whileHeld(Function<AppUser, T> work) {
        boolean wasGoingOn = !isStopped();
        if (wasGoingOn) {
            pause();
        }
        boolean isPaused = wasGoingOn && isPaused();
        try {
            user.settleIn();
            return work.apply(user);
        } finally {
            if (isPaused) {
                goOn("on");
            }
        }
    }

    private boolean isPaused() {
        return debuggee.stop().filter(stop -> stop.reason().equals(PAUSE)).isPresent();
    }

    private void requireItStarted() {
        if (debuggee.isLost() && debuggee.run() == 0) {
            awaitOrFail(neverStarted);
        }
    }

    private boolean isOpenedWithin(Duration longest, Message copy) {
        int next = copy.number("run").orElse(0) + (copy.text("ending").isPresent() ? 1 : 0);
        return debuggee.awaitRun(next, longest);
    }

    String resume(String how, Wait wait) {
        if (how.equals(PAUSE)) {
            pause();
        } else {
            requireStopped();
            goOn(how);
            debuggee.awaitNews(wait.until(), wait.longest());
        }
        return describe(List.of());
    }

    private void goOn(String how) {
        debuggee.willGoOn();
        line.ask(WAYS_ON.get(how));
    }

    private void pause() {
        requireGoingOn();
        line.ask(PAUSE);
        if (!debuggee.awaitStop(LONGEST_PAUSE)) {
            requireGoingOn();
            throw new ToolFailed("the app is in the middle of something that has taken more than "
                    + describe(LONGEST_PAUSE) + ". It stops as soon as that is done.");
        }
    }

    private void requireGoingOn() {
        if (isStopped()) {
            throw new ToolFailed("the app is stopped already");
        }
        requireRunning();
    }

    boolean isStopped() {
        return debuggee.stop().isPresent();
    }

    boolean isGoingOn() {
        return !isStopped() && debuggee.ending().isEmpty();
    }

    void requireRunning() {
        debuggee.ending().ifPresent(how -> {
            throw new ToolFailed(how);
        });
    }

    void requireGoingOnOrDescribe(List<String> problems) {
        if (!isGoingOn()) {
            throw new ToolFailed(describe(problems));
        }
    }

    private void requireStopped() {
        if (!isStopped()) {
            throw new ToolFailed("the app is not stopped. Set a breakpoint and let it come there, or resume with pause.");
        }
    }

    boolean isStoppedInCode() {
        return isStopped() && stopped.hasCalls();
    }

    void requireCodeOrDescribe(List<String> problems) {
        requireRunning();
        if (isStopped() && !stopped.hasCalls()) {
            throw new ToolFailed(describe(problems));
        }
    }

    private void requireStoppedInCode() {
        requireStopped();
        if (!stopped.hasCalls()) {
            throw new ToolFailed("none of the app's code has run, so there is nothing to look into: "
                    + "check_app says why it stopped");
        }
    }

    String look(int call, Optional<String> value) {
        requireStoppedInCode();
        return value.isPresent() ? stopped.describeValue(value.get(), call) : stopped.describe(call);
    }

    String evaluate(String source, int call, Duration longest) {
        requireStoppedInCode();
        try {
            return new EvaluatedCode(line, debuggee).run(source, call, longest);
        } catch (TimeoutException unfinished) {
            line.ask(PAUSE);
            throw new ToolFailed(debuggee.takePrinted() + "The code did not finish in " + describe(longest)
                    + ", so it was stopped. The app is still where it was.");
        }
    }

    String evaluateAsItRuns(String source, Duration longest) {
        pause();
        boolean isPaused = isPaused();
        try {
            return evaluate(source, NEWEST_CALL, longest)
                    + (isPaused ? "" : "\n\nThe app came to a stop of its own first: check_app says where.");
        } finally {
            if (isPaused) {
                goOn("on");
            }
        }
    }

    static String describe(Duration longest) {
        return longest.toSeconds() + (longest.toSeconds() == 1 ? " second" : " seconds");
    }

    String describe(List<String> problems) {
        Optional<Debuggee.Stop> stop = debuggee.stop();
        String printed = debuggee.takePrinted();
        List<String> parts = new ArrayList<>(problems);
        parts.add("Run " + debuggee.run() + describeStanding(stop, !problems.isEmpty()));
        parts.add(printed.isEmpty() ? "Nothing was printed." : "Printed:\n" + printed.stripTrailing());
        if (isStoppedInCode()) {
            parts.add(stopped.describe(NEWEST_CALL));
        }
        return String.join("\n\n", parts);
    }

    private String describeStanding(Optional<Debuggee.Stop> stop, boolean isBeforeSave) {
        if (stop.isPresent()) {
            return " is stopped" + stopped.describePlace().map(at -> " at " + at).orElse("") + " "
                    + REASONS.getOrDefault(stop.get().reason(), "")
                    + stop.get().text().map(text -> ":\n" + text).orElse(".");
        }
        Optional<String> ending = debuggee.ending();
        if (ending.isPresent()) {
            return " has ended. " + ending.get()
                    + (debuggee.isLost() ? " run_app starts it again." : " A saved change starts it again.");
        }
        return " is going on" + (debuggee.waits() ? ", waiting for something to happen" : "")
                + (isBeforeSave ? ", with the files from before." : ".");
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (IOException closedAlready) {
            debuggee.tellLost();
        }
        started.close();
    }
}
