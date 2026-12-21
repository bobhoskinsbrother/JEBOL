package org.jebol.application;

import org.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;


class EmbeddingTest {

    @Nested
    @DisplayName("running a script and getting a value back")
    class Running {

        @Test
        void producesAValue() {
            ScriptOutcome outcome = AnInterpreter.create().run("add 1 2");

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.PRODUCED_VALUE);
            assertThat(outcome.display()).isEqualTo("3");
        }

        @Test
        @DisplayName("a failing script reports why without throwing")
        void concludesAFailingScript() {
            ScriptOutcome outcome = AnInterpreter.create().run("divide 1 0");

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.RAISED);
            assertThat(outcome.errorId()).contains("zero-divide");
        }

        @Test
        @DisplayName("a syntax error is a conclusion too, not a different type of thing")
        void concludesASyntaxError() {
            ScriptOutcome outcome = AnInterpreter.create().run("1 + ]");

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.RAISED);
        }

        @Test
        @DisplayName("state persists between runs on the same interpreter")
        void carriesStateBetweenRuns() {
            Interpreter interpreter = AnInterpreter.create();

            interpreter.run("total: 10");

            assertThat(interpreter.run("multiply total 2").display()).isEqualTo("20");
        }

        @Test
        @DisplayName("two interpreters do not see each other")
        void interpretersAreIsolated() {
            Interpreter first = AnInterpreter.create();
            Interpreter second = AnInterpreter.create();

            first.run("shared: \"first\"");
            second.run("shared: \"second\"");

            assertThat(first.run("shared").display()).isEqualTo("\"first\"");
            assertThat(second.run("shared").display()).isEqualTo("\"second\"");
        }
    }

    @Nested
    @DisplayName("bounds, which are enforced rather than advertised")
    class Bounds {

        @Test
        @DisplayName("a script that runs too long is stopped")
        void stopARunawayScript() {
            Interpreter interpreter = AnInterpreter.withBounds(
                    org.jebol.application.Bounds.standard()
                            .withTimeLimit(Duration.ofMillis(200)));

            long before = System.nanoTime();
            ScriptOutcome outcome = interpreter.run("while [true] [1]");
            Duration took = Duration.ofNanos(System.nanoTime() - before);

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.TIMED_OUT);
            assertThat(took)
                    .as("must stop near its deadline, not run on")
                    .isLessThan(Duration.ofSeconds(5));
        }

        @Test
        @DisplayName("the evaluator checks its bounds every thousand steps unless the host says otherwise")
        void checksEveryThousandStepsByDefault() {
            assertThat(org.jebol.application.Bounds.standard().checkEvery()).isEqualTo(1_000);
        }

        @Test
        @DisplayName("a host may have it check every step, and a runaway script is still stopped")
        void checksEveryStepWhenTheHostAsks() {
            Interpreter interpreter = AnInterpreter.withBounds(
                    org.jebol.application.Bounds.standard()
                            .withCheckEvery(1)
                            .withTimeLimit(Duration.ofMillis(200)));

            assertThat(interpreter.run("while [true] [1]").conclusion()).isEqualTo(Conclusion.TIMED_OUT);
        }

        @Test
        @DisplayName("a count of no steps between checks is refused")
        void refusesNoStepsBetweenChecks() {
            org.jebol.application.Bounds standard = org.jebol.application.Bounds.standard();

            assertThatIllegalArgumentException().isThrownBy(() -> standard.withCheckEvery(0));
        }

        @Test
        @DisplayName("and the interpreter is usable afterwards")
        void letTheInterpreterSurviveATimeout() {
            Interpreter interpreter = AnInterpreter.withBounds(
                    org.jebol.application.Bounds.standard()
                            .withTimeLimit(Duration.ofMillis(200)));

            interpreter.run("while [true] [1]");

            assertThat(interpreter.run("add 1 1").display()).isEqualTo("2");
        }

        @Test
        @DisplayName("a script that nests too deep is stopped")
        void deepNestingIsStopped() {
            Interpreter interpreter = AnInterpreter.withBounds(
                    org.jebol.application.Bounds.standard().withMaximumNesting(100));

            ScriptOutcome outcome = interpreter.run(
                    "forever: func [n] [forever n] forever 1");

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.RAISED);
            assertThat(outcome.errorId()).contains("stack-overflow");
        }

        @Test
        @DisplayName("an ordinary script is not troubled by the bounds")
        void ordinaryWorkIsUnaffected() {
            Interpreter interpreter = AnInterpreter.withBounds(
                    org.jebol.application.Bounds.standard()
                            .withTimeLimit(Duration.ofSeconds(5)));

            ScriptOutcome outcome = interpreter.run(
                    "total: 0 repeat i 1000 [total: add total i] total");

            assertThat(outcome.conclusion()).isEqualTo(Conclusion.PRODUCED_VALUE);
            assertThat(outcome.display()).isEqualTo("500500");
        }
    }

    @Nested
    @DisplayName("cancellation, so a host can stop a script it no longer wants")
    class Cancellation {

        @Test
        @DisplayName("a host can stop a running script from another thread")
        void letsAHostCancel() throws Exception {
            CountDownLatch scriptIsRunning = new CountDownLatch(1);
            Interpreter interpreter = AnInterpreter.createWithOutput(text -> scriptIsRunning.countDown());
            ExecutorService worker = Executors.newSingleThreadExecutor();
            try {
                Future<ScriptOutcome> running =
                        worker.submit(() -> interpreter.run("""
                                print "running" while [true] [1]"""));

                scriptIsRunning.await();
                interpreter.cancel();

                assertThat(running.get().conclusion()).isEqualTo(Conclusion.CANCELLED);
            } finally {
                worker.shutdownNow();
            }
        }

        @Test
        @DisplayName("cancelling when nothing is running is harmless")
        void doesNoHarmWhenIdle() {
            Interpreter interpreter = AnInterpreter.create();

            interpreter.cancel();

            assertThat(interpreter.run("add 1 1").display()).isEqualTo("2");
        }
    }

    @Nested
    @DisplayName("many interpreters at once, which is how concurrency is had")
    class ManyAtOnce {

        private static final String A_PAIR_OF_BYTES = """
                register pair8!: make struct! [x [uint8!] y [uint8!]]""";

        private static final String A_PAIR_OF_SHORTS = """
                register pair8!: make struct! [x [uint16!] y [uint16!]]""";

        private static final String THE_SIZE_OF_A_RECORD_HOLDING_A_PAIR = """
                length? load {#(struct! [id [uint8!] pos [struct! pair8!]] [id: 1])}""";

        @Test
        @DisplayName("a construction literal is laid out by the interpreter reading it, not the newest one")
        void keepAConstructionLiteralInItsOwnInterpreter() {
            Interpreter older = AnInterpreter.create();
            older.run(A_PAIR_OF_BYTES);
            Interpreter newer = AnInterpreter.create();
            newer.run(A_PAIR_OF_SHORTS);

            assertThat(older.run(THE_SIZE_OF_A_RECORD_HOLDING_A_PAIR).display()).isEqualTo("3");
            assertThat(newer.run(THE_SIZE_OF_A_RECORD_HOLDING_A_PAIR).display()).isEqualTo("5");
        }

        @Test
        @DisplayName("a layout registered only in another interpreter is unknown here")
        void doNotKnowALayoutRegisteredElsewhere() {
            Interpreter older = AnInterpreter.create();
            Interpreter newer = AnInterpreter.create();
            newer.run(A_PAIR_OF_BYTES);

            assertThat(older.run(THE_SIZE_OF_A_RECORD_HOLDING_A_PAIR).conclusion())
                    .isEqualTo(Conclusion.RAISED);
        }

        @Test
        @DisplayName("interpreters reading construction literals in parallel each use their own layouts")
        void keepConstructionLiteralsReadInParallelApart() throws Exception {
            ExecutorService workers = Executors.newFixedThreadPool(8);
            try {
                List<Future<String>> sizes = workers.invokeAll(
                        java.util.stream.IntStream.rangeClosed(1, 40)
                                .mapToObj(number -> (Callable<String>) () -> {
                                    Interpreter own = AnInterpreter.create();
                                    own.run(number % 2 == 0 ? A_PAIR_OF_BYTES : A_PAIR_OF_SHORTS);
                                    return own.run(THE_SIZE_OF_A_RECORD_HOLDING_A_PAIR).display();
                                }).collect(Lists.snapshot()));

                for (int number = 1; number <= 40; number++) {
                    assertThat(sizes.get(number - 1).get())
                            .as("interpreter %d", number)
                            .isEqualTo(number % 2 == 0 ? "3" : "5");
                }
            } finally {
                workers.shutdownNow();
            }
        }

        @Test
        @DisplayName("one interpreter per task, running in parallel")
        void interpretersRunIndependentlyInParallel() throws Exception {
            ExecutorService workers = Executors.newFixedThreadPool(8);
            try {
                List<Future<String>> answers = workers.invokeAll(
                        java.util.stream.IntStream.rangeClosed(1, 40)
                                .mapToObj(number -> (Callable<String>) () -> {
                                    Interpreter own = AnInterpreter.create();
                                    own.run("n: " + number);
                                    return own.run("multiply n n").display();
                                }).collect(Lists.snapshot()));

                for (int number = 1; number <= 40; number++) {
                    assertThat(answers.get(number - 1).get())
                            .as("interpreter %d", number)
                            .isEqualTo(Long.toString((long) number * number));
                }
            } finally {
                workers.shutdownNow();
            }
        }
    }

    @Nested
    @DisplayName("output belongs to the host")
    class Output {

        @Test
        void sendsPrintedTextWhereTheHostSaid() {
            StringBuilder captured = new StringBuilder();
            Interpreter interpreter = AnInterpreter.createWithOutput(captured::append);

            interpreter.run("print \"from the script\"");

            assertThat(captured.toString()).contains("from the script");
        }
    }
}
