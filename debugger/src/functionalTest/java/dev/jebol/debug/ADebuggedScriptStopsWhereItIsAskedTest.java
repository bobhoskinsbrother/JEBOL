package dev.jebol.debug;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.application.Bounds;
import dev.jebol.application.Conclusion;
import dev.jebol.application.Interpreter;
import dev.jebol.application.PlatformUnderTest;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.domain.eval.watch.Evaluation;
import dev.jebol.domain.eval.watch.PausedRun;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.Molder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class ADebuggedScriptStopsWhereItIsAskedTest {

    private static final String ENDED = "ended";
    private static final String WENT_ON = "went on";
    private static final String WAITS = "waits";
    private static final Runnable NOTHING = () -> {
    };

    private static final String CALLS = """
            REBOL []
            inner: func [n] [
                n: n + 1
                n * 2
            ]
            outer: func [n] [
                a: inner n
                a + 1
            ]
            b: outer 5
            c: outer 6
            """;

    private static final String LOOP = """
            REBOL []
            total: 0
            repeat i 5 [
                total: total + i
            ]
            total
            """;

    @TempDir
    private Path folder;

    private final BlockingQueue<String> seen = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> printed = new LinkedBlockingQueue<>();
    private final Debugger.Listener listener = new Debugger.Listener() {

        @Override
        public void stopped(Stop stop) {
            seen.add(stop.reason().name().toLowerCase() + stop.text().map(text -> " " + text).orElse(""));
        }

        @Override
        public void wentOn() {
            seen.add(WENT_ON);
        }

        @Override
        public void waits() {
            seen.add(WAITS);
        }

        @Override
        public void printed(String text) {
            printed.add(text);
        }

        @Override
        public void moved(StandingBreakpoint breakpoint) {
            seen.add("moved to " + breakpoint.line());
        }
    };
    private final Debugger debugger = new Debugger(new SourceFiles() {

        @Override
        public Optional<String> findPath(Interpreter running, String address) {
            return Optional.of(address);
        }

        @Override
        public String identify(String path) {
            return path;
        }

        @Override
        public Optional<String> read(String path) {
            return Optional.empty();
        }
    });
    private final DebugSession session = debugger.openSession();
    private final AtomicReference<Runnable> whenHereIsPrinted = new AtomicReference<>(NOTHING);
    private Interpreter interpreter;
    private CompletableFuture<ScriptOutcome> outcome;

    @BeforeEach
    void attach() {
        session.attach(listener);
    }

    @AfterEach
    void letTheRunEnd() {
        if (interpreter != null) {
            interpreter.close();
            outcome.join();
        }
    }

    private String write(String name, String source) {
        try {
            Path written = Files.write(folder.resolve(name), source.getBytes(StandardCharsets.UTF_8));
            return "/" + folder.relativize(written);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    private List<Integer> breakAt(String name, String source, Breakpoint... asked) {
        return session.setBreakpoints(write(name, source), source, List.of(asked)).stream()
                .map(StandingBreakpoint::line).collect(Lists.snapshot());
    }

    private static Breakpoint at(int line) {
        return Breakpoint.at(line);
    }

    private void start(String source) {
        write("main.reb", source);
        interpreter = Interpreter.createOn(
                PlatformUnderTest.current().ports().withFiles(FileSystemPort.rootFileSystem(folder)),
                this::actOnPrint,
                Bounds.standard().withoutTimeLimit()
                        .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY)
                        .add(debugger.breakpointWord()));
        debugger.watch(interpreter);
        outcome = CompletableFuture.supplyAsync(() -> {
            ScriptOutcome ended = interpreter.run("do %main.reb");
            seen.add(ENDED);
            return ended;
        }, work -> new Thread(work).start());
    }

    private void actOnPrint(String text) {
        if (text.contains("here")) {
            whenHereIsPrinted.getAndSet(NOTHING).run();
        }
    }

    private String awaitStop() {
        try {
            return seen.take();
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
    }

    private String stopThenPlace() {
        String stop = awaitStop();
        return stop.equals(ENDED) ? stop : stop + " " + place();
    }

    private String place() {
        return ask(run -> run.calls().isEmpty()
                ? "nowhere"
                : run.calls().get(0).name() + ":" + run.calls().get(0).line());
    }

    private <T> T ask(Function<PausedRun, T> question) {
        return send(question).join();
    }

    private <T> CompletableFuture<T> send(Function<PausedRun, T> question) {
        CompletableFuture<T> answered = new CompletableFuture<>();
        session.ask(question, new Answer<>() {
            @Override
            public void gave(T value) {
                answered.complete(value);
            }

            @Override
            public void refused(Throwable why) {
                answered.completeExceptionally(why);
            }
        });
        return answered;
    }

    private int lineOfNewestCall() {
        return ask(run -> run.calls().get(0).line());
    }

    private int lineOfCaller() {
        return ask(run -> run.calls().get(1).line());
    }

    private String evaluate(String source) {
        return ask(run -> switch (run.calls().get(0).evaluate(source)) {
            case Evaluation.Gave gave -> Molder.mold(gave.value());
            case Evaluation.Refused refused -> refused.error().errorId();
            case Evaluation.Halted halted -> "halted";
        });
    }

    private String step(Step step) {
        session.goOn(Optional.of(step));
        return stopThenPlace();
    }

    private String goOn() {
        session.goOn(Optional.empty());
        return stopThenPlace();
    }

    @Test
    @DisplayName("a breakpoint stops the run each time it comes to the line")
    void aBreakpointStopsEachTime() {
        breakAt("main.reb", CALLS, at(4));
        start(CALLS);

        assertThat(stopThenPlace()).isEqualTo("breakpoint inner:4");
        assertThat(evaluate("n")).isEqualTo("6");
        assertThat(goOn()).isEqualTo("breakpoint inner:4");
        assertThat(evaluate("n")).isEqualTo("7");
        assertThat(goOn()).isEqualTo(ENDED);
        assertThat(Molder.mold(outcome.join().value())).isEqualTo("15");
    }

    @Test
    @DisplayName("a loop comes to its line once a round, and a block on the same line is not another arrival")
    void aLoopStopsOnceARound() {
        String source = """
                REBOL []
                repeat i 2 [
                    if i > 0 [a: i b: i]
                ]
                loop 3 [a: a + 1]
                """;
        breakAt("main.reb", source, at(3), at(5));
        start(source);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:3");
        assertThat(goOn()).isEqualTo("breakpoint main.reb:3");
        assertThat(goOn()).isEqualTo("breakpoint main.reb:5");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("what is left of a line after a call on it returns is not another arrival")
    void theRestOfALineIsNotAnotherArrival() {
        String source = """
                REBOL []
                one: does [
                    1
                ]
                a: one + one + one
                """;
        breakAt("main.reb", source, at(5), at(3));
        start(source);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:5");
        assertThat(goOn()).isEqualTo("breakpoint one:3");
        assertThat(goOn()).isEqualTo("breakpoint one:3");
        assertThat(goOn()).isEqualTo("breakpoint one:3");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    private void startThenBreakWhenItPrints(String source, int line) {
        whenHereIsPrinted.set(() -> breakAt("main.reb", source, at(line)));
        start(source);
    }

    @Test
    @DisplayName("a breakpoint set while the run is in the middle of its line stops it the next time it comes there")
    void aBreakpointSetOnTheRunningLineWaitsForTheNextArrival() {
        startThenBreakWhenItPrints("""
                REBOL []
                count: 0
                loop 3 [
                    print "here" count: count + 1
                ]
                """, 4);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:4");
        assertThat(evaluate("count")).isEqualTo("1");
        assertThat(goOn()).isEqualTo("breakpoint main.reb:4");
        assertThat(evaluate("count")).isEqualTo("2");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a breakpoint set on a line while it is in a call, or before a block on it runs, waits for the next arrival too")
    void theRestOfTheRunningLineIsNotAnArrival() {
        for (String rest : List.of("say count: count + 1", "if say [count: count + 1]", "count: count + (say 1)")) {
            startThenBreakWhenItPrints(String.format("""
                    REBOL []
                    count: 0
                    say: does [
                        print "here"
                        true
                    ]
                    loop 2 [
                        %s
                    ]
                    """, rest), 8);

            assertThat(stopThenPlace()).as(rest).isEqualTo("breakpoint main.reb:8");
            assertThat(evaluate("count")).as(rest).isEqualTo("1");
            assertThat(goOn()).as(rest).isEqualTo(ENDED);
            session.setBreakpoints("/main.reb", "", List.of());
        }
    }

    @Test
    @DisplayName("a breakpoint set in the middle of a line with a whole loop on it stops the run at the next round")
    void aLoopOnOneLineComesRound() {
        startThenBreakWhenItPrints("""
                REBOL []
                count: 0
                loop 3 [print "here" count: count + 1]
                """, 3);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:3");
        assertThat(evaluate("count")).isEqualTo("1");
        assertThat(goOn()).isEqualTo("breakpoint main.reb:3");
        assertThat(evaluate("count")).isEqualTo("2");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a breakpoint set just before the run comes to its line stops it there, also in a call and on the first line of a file")
    void aBreakpointSetBeforeItsLineIsNotMissed() {
        startThenBreakWhenItPrints("""
                REBOL []
                next-line: does [
                    print "here"
                    a: 1
                ]
                next-line
                """, 4);
        assertThat(stopThenPlace()).isEqualTo("breakpoint next-line:4");
        assertThat(goOn()).isEqualTo(ENDED);

        String oneLine = "REBOL [] a: 1 b: 2";
        write("here.reb", oneLine);
        session.setBreakpoints("/main.reb", "", List.of());
        whenHereIsPrinted.set(() -> breakAt("here.reb", oneLine, at(1)));
        start("""
                REBOL []
                do probe %here.reb
                """);
        assertThat(stopThenPlace()).isEqualTo("breakpoint here.reb:1");
        assertThat(evaluate("value? 'a")).isEqualTo("#(false)");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a breakpoint on a line without code stands on the next that has some")
    void aBreakpointMovesToCode() {
        String source = "REBOL []\n\n; first\na: 1\n";

        assertThat(breakAt("main.reb", source, at(2), at(4), at(9))).containsExactly(4, 4, Breakpoint.NOWHERE);

        start(source);
        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:4");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a condition says which arrivals stop the run, and one that fails stops it and says why")
    void aConditionIsAsked() {
        breakAt("main.reb", LOOP, at(4).onlyIf("i = 4"));
        start(LOOP);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:4");
        assertThat(evaluate("i")).isEqualTo("4");

        breakAt("main.reb", LOOP, at(4).onlyIf("i = no-such-word"));
        assertThat(goOn()).isEqualTo("breakpoint main.reb:4");
        assertThat(printed.poll()).contains("i = no-such-word").contains("no-such-word has no value");
    }

    @Test
    @DisplayName("a breakpoint with a message prints it and does not stop")
    void aMessageIsPrinted() {
        breakAt("main.reb", LOOP, at(4).printing("round {i} of {2 + 3}, {1 / 0}").onlyIf("i > 3"));
        start(LOOP);

        assertThat(stopThenPlace()).isEqualTo(ENDED);
        assertThat(printed).hasSize(2);
        assertThat(printed.poll()).startsWith("round 4 of 5, ").contains("divide by zero");
        assertThat(printed.poll()).startsWith("round 5 of 5, ");
    }

    @Test
    @DisplayName("stepping over goes line by line and on to the caller, into goes into a call, out leaves it")
    void stepsAreTaken() {
        breakAt("main.reb", CALLS, at(10));
        start(CALLS);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:10");
        assertThat(step(Step.INTO)).isEqualTo("step outer:7");
        assertThat(step(Step.OVER)).isEqualTo("step outer:8");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:11");
        assertThat(step(Step.INTO)).isEqualTo("step outer:7");
        assertThat(step(Step.INTO)).isEqualTo("step inner:3");
        assertThat(step(Step.INTO)).isEqualTo("step inner:4");
        assertThat(step(Step.OUT)).isEqualTo("step outer:8");
        assertThat(step(Step.OUT)).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("stepping over goes into the blocks a line runs, and past the calls it makes of itself")
    void steppingOverGoesThroughBlocksAndPastCalls() {
        String source = """
                REBOL []
                down: func [n] [
                    if n > 0 [
                        down n - 1
                    ]
                    n
                ]
                a: collect [
                    keep down 3
                    foreach x [1 2] [
                        keep x
                    ]
                ]
                b: a
                """;
        breakAt("main.reb", source, at(8));
        start(source);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:8");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:9");
        assertThat(step(Step.INTO)).isEqualTo("step down:3");
        assertThat(step(Step.OVER)).isEqualTo("step down:4");
        assertThat(step(Step.OVER)).isEqualTo("step down:6");
        assertThat(evaluate("n")).isEqualTo("3");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:10");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:11");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:11");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:14");
        assertThat(step(Step.OVER)).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("stepping over a line that runs another file stays in this one, and from its end comes back")
    void steppingOverAnotherFile() {
        String part = """
                REBOL [type: module name: part exports: [twice]]
                twice: func [n] [
                    n * 2
                ]
                """;
        String more = "REBOL []\nm: 1\nm: 2\n";
        String source = """
                REBOL []
                import %part.reb
                do %more.reb
                a: twice 2
                do %more.reb
                b: 1
                """;
        write("part.reb", part);
        write("more.reb", more);
        breakAt("main.reb", source, at(2));
        start(source);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:2");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:3");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:4");
        assertThat(step(Step.INTO)).isEqualTo("step twice:3");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:5");
        assertThat(step(Step.INTO)).isEqualTo("step more.reb:2");
        assertThat(step(Step.OVER)).isEqualTo("step more.reb:3");
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:6");
    }

    @Test
    @DisplayName("a breakpoint met during a step stops the run there")
    void aBreakpointEndsAStep() {
        breakAt("main.reb", CALLS, at(10), at(4));
        start(CALLS);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:10");
        assertThat(step(Step.OVER)).isEqualTo("breakpoint inner:4");
        breakAt("main.reb", CALLS);
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a script that goes round for ever is paused, and goes on until it is told to end")
    void aRunIsPaused() {
        start("""
                REBOL []
                a: 0
                forever [
                    if a > 1 [break]
                ]
                a: 3
                """);
        session.pause();

        assertThat(awaitStop()).isEqualTo("pause");
        while (ask(run -> run.calls().get(0).line()) < 3) {
            step(Step.OVER);
        }
        evaluate("a: 2");
        assertThat(goOn()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a script that waits for something to happen says so once, and is paused where it waits")
    void aWaitingRunIsPaused() {
        start("""
                REBOL []
                wait 0.01
                a: 1
                wait none
                """);
        assertThat(awaitStop()).isEqualTo(WAITS);

        session.pause();
        assertThat(awaitStop()).isEqualTo("pause");
        assertThat(lineOfNewestCall()).isEqualTo(4);
        assertThat(evaluate("a: a + 1")).isEqualTo("2");
        session.goOn(Optional.empty());
        assertThat(awaitStop()).isEqualTo(WAITS);

        session.pause();
        assertThat(awaitStop()).isEqualTo("pause");
        assertThat(evaluate("a")).isEqualTo("2");
    }

    @Test
    @DisplayName("a script whose own loop waits for a time says so once it comes back to that wait, and again after a pause")
    void aRunThatComesBackToATimedWaitSaysSo() {
        start("""
                REBOL []
                wait 0.01
                turns: 0
                forever [
                    wait 0.01
                    turns: turns + 1
                ]
                """);
        assertThat(awaitStop()).isEqualTo(WAITS);

        session.pause();
        assertThat(awaitStop()).isEqualTo("pause");
        assertThat(evaluate("turns > 0")).isEqualTo("#(true)");
        session.goOn(Optional.empty());
        assertThat(awaitStop()).isEqualTo(WAITS);

        session.pause();
        assertThat(awaitStop()).isEqualTo("pause");
    }

    @Test
    @DisplayName("a script that waits for a time is paused before the time is up, and does not say it waits")
    void aRunIsPausedInATimedWait() {
        start("""
                REBOL []
                wait 600
                """);

        session.pause();

        assertThat(awaitStop()).isEqualTo("pause");
        assertThat(lineOfNewestCall()).isEqualTo(2);
    }

    @Test
    @DisplayName("an error stops the run where it was raised, one that is caught only when every one is asked for")
    void errorsStopTheRun() {
        String source = """
                REBOL []
                part: func [n] [
                    10 / n
                ]
                a: try [part 0]
                part 0
                """;
        session.stopAtErrors(ErrorStops.UNCAUGHT);
        start(source);

        assertThat(awaitStop()).startsWith("error").contains("attempt to divide by zero");
        assertThat(place()).isEqualTo("part:3");
        assertThat(lineOfCaller()).isEqualTo(6);
        assertThat(goOn()).isEqualTo(ENDED);

        session.stopAtErrors(ErrorStops.EVERY);
        start(source);
        awaitStop();
        assertThat(lineOfCaller()).isEqualTo(5);
        assertThat(step(Step.OVER)).isEqualTo("step main.reb:6");
    }

    @Test
    @DisplayName("an error that text the script loaded catches stops the run only when every one is asked for")
    void loadedTextCatchesItsErrors() {
        String source = """
                REBOL []
                part: func [n] [
                    10 / n
                ]
                do {a: try [part 0]}
                do load {b: attempt [part 0]}
                run: func [code [block!]] [try code]
                run load {part 0}
                do {part 0}
                """;
        session.stopAtErrors(ErrorStops.UNCAUGHT);
        start(source);

        assertThat(awaitStop()).startsWith("error").contains("attempt to divide by zero");
        assertThat(place()).isEqualTo("part:3");
        assertThat(lineOfCaller()).isEqualTo(9);
        assertThat(goOn()).isEqualTo(ENDED);

        session.stopAtErrors(ErrorStops.EVERY);
        start(source);
        awaitStop();
        assertThat(lineOfCaller()).isEqualTo(5);
    }

    @Test
    @DisplayName("an error about a block says the line of the block where it went wrong")
    void anErrorSaysTheLineOfItsBlock() {
        session.stopAtErrors(ErrorStops.UNCAUGHT);
        start("""
                REBOL []
                cause-error 'script 'invalid-arg reduce [next [
                    pen
                    12:30
                ]]
                """);

        assertThat(awaitStop()).startsWith("error").endsWith("(main.reb line 4)");
        assertThat(lineOfNewestCall()).isEqualTo(2);
    }

    @Test
    @DisplayName("a halt over an error that a library caught about the script's block stops there, and no other halt does")
    void aHaltOverAnErrorOfTheScriptsStopsTheRun() {
        String library = """
                REBOL []
                do {refuse: func [b] [if error? try [cause-error 'script 'invalid-arg reduce [b]] [%s]]}
                """;
        session.stopAtErrors(ErrorStops.UNCAUGHT);
        start(String.format(library, "halt") + """
                refuse [
                    12:30
                ]
                """);

        assertThat(awaitStop()).startsWith("error").endsWith("(main.reb line 4)");
        assertThat(lineOfNewestCall()).isEqualTo(3);
        assertThat(goOn()).isEqualTo(ENDED);

        start(String.format(library, "none") + """
                refuse [12:30]
                halt
                """);
        assertThat(awaitStop()).isEqualTo(ENDED);
        start(String.format(library, "halt") + "refuse load {12:30}");
        assertThat(awaitStop()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("BREAKPOINT in the code stops the run, also in code made while running, and does nothing undebugged")
    void theBreakpointWordStopsTheRun() {
        String source = """
                REBOL []
                a: 1
                do "a: 2 breakpoint a: 3"
                breakpoint
                a
                """;
        start(source);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:3");
        assertThat(evaluate("a")).isEqualTo("2");
        assertThat(goOn()).isEqualTo("breakpoint main.reb:4");
        session.letGo();
        assertThat(stopThenPlace()).isEqualTo(ENDED);
        assertThat(Molder.mold(outcome.join().value())).isEqualTo("3");

        start(source);
        assertThat(awaitStop()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("when the debugger lets go the run goes on, past every breakpoint")
    void lettingGoForgetsEverything() {
        breakAt("main.reb", CALLS, at(4), at(10));
        start(CALLS);

        assertThat(stopThenPlace()).isEqualTo("breakpoint main.reb:10");
        session.letGo();
        assertThat(awaitStop()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("a run closed while it is stopped ends, and the next has the same breakpoints")
    void aStoppedRunCanBeClosed() {
        breakAt("main.reb", CALLS, at(4));
        start(CALLS);
        assertThat(stopThenPlace()).isEqualTo("breakpoint inner:4");

        interpreter.close();
        assertThat(awaitStop()).isEqualTo(WENT_ON);
        assertThat(awaitStop()).isEqualTo(ENDED);
        assertThat(outcome.join().conclusion()).isEqualTo(Conclusion.CANCELLED);

        start(CALLS);
        assertThat(stopThenPlace()).isEqualTo("breakpoint inner:4");
        assertThat(goOn()).isEqualTo("breakpoint inner:4");
    }

    @Test
    @DisplayName("a question asked of a run that is not stopped is refused, and so is a step")
    void onlyAStoppedRunIsAsked() {
        assertThat(send(PausedRun::calls)).isCompletedExceptionally();
        assertThat(session.goOn(Optional.of(Step.OVER))).isFalse();

        breakAt("main.reb", CALLS, at(11));
        start(CALLS);
        awaitStop();
        assertThat(session.goOn(Optional.empty())).isTrue();
        assertThat(awaitStop()).isEqualTo(ENDED);
        assertThat(send(PausedRun::calls)).isCompletedExceptionally();
    }

    @Test
    @DisplayName("QUIT in what is asked ends the script, and whoever asked is told")
    void quittingEndsTheScript() {
        breakAt("main.reb", CALLS, at(10));
        start(CALLS);
        awaitStop();

        CompletableFuture<Evaluation> asked = send(run -> run.calls().get(0).evaluate("quit"));

        assertThat(awaitStop()).isEqualTo(WENT_ON);
        assertThat(awaitStop()).isEqualTo(ENDED);
        assertThat(asked).isCompletedExceptionally();
    }

    @Test
    @DisplayName("asked to, a run stops at its first value, and the next run does not")
    void aRunStopsAtItsStart() {
        debugger.stopAtStart();
        start(CALLS);

        assertThat(stopThenPlace()).isEqualTo("entry main.reb:2");
        assertThat(goOn()).isEqualTo(ENDED);

        start(CALLS);
        assertThat(awaitStop()).isEqualTo(ENDED);
    }

    @Test
    @DisplayName("nothing stops a run until someone is attached")
    void nothingStopsAnUnattendedRun() {
        session.letGo();
        breakAt("main.reb", CALLS, at(4));
        session.stopAtErrors(ErrorStops.EVERY);
        start(CALLS);
        assertThat(awaitStop()).isEqualTo(ENDED);

        session.attach(listener);
        start(CALLS);
        assertThat(stopThenPlace()).isEqualTo("breakpoint inner:4");
    }

    @Test
    @DisplayName("an evaluation that never ends is halted by a pause, and the run stays where it is")
    void aPauseHaltsAnEvaluation() {
        breakAt("main.reb", CALLS, at(10));
        start(CALLS);
        awaitStop();

        CompletableFuture<Evaluation> endless = evaluateEndlessly();
        CompletableFuture<Integer> after = send(run -> run.calls().get(0).line());
        session.pause();

        assertThat(endless.join()).isInstanceOf(Evaluation.Halted.class);
        assertThat(after.join()).isEqualTo(10);
        session.pause();
        assertThat(goOn()).isEqualTo(ENDED);
        assertThat(Molder.mold(outcome.join().value())).isEqualTo("15");
    }

    @Test
    @DisplayName("going on halts an evaluation that never ends, refuses what waits behind it, and leaves the run whole")
    void goingOnHaltsAnEvaluation() {
        breakAt("main.reb", CALLS, at(10));
        start(CALLS);
        awaitStop();

        CompletableFuture<Evaluation> endless = evaluateEndlessly();
        CompletableFuture<Integer> after = send(run -> run.calls().get(0).line());

        assertThat(goOn()).isEqualTo(ENDED);
        assertThat(endless.join()).isInstanceOf(Evaluation.Halted.class);
        assertThat(after).isCompletedExceptionally();
        assertThat(Molder.mold(outcome.join().value())).isEqualTo("15");
    }

    private CompletableFuture<Evaluation> evaluateEndlessly() {
        CountDownLatch begun = new CountDownLatch(1);
        CompletableFuture<Evaluation> endless = send(run -> {
            begun.countDown();
            return run.calls().get(0).evaluate("forever []");
        });
        try {
            begun.await();
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
        return endless;
    }

    @Test
    @DisplayName("the lines of a recursive function are reached once in each call")
    void eachCallArrivesByItself() {
        String source = """
                REBOL []
                down: func [n] [
                    if n > 0 [down n - 1]
                ]
                down 2
                """;
        breakAt("main.reb", source, at(3));
        start(source);
        List<String> found = new ArrayList<>();

        for (String stop = stopThenPlace(); !stop.equals(ENDED); stop = goOn()) {
            found.add(evaluate("n"));
        }

        assertThat(found).containsExactly("2", "1", "0");
    }
}
