package dev.jebol.application;

import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.PausePort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AWaitsTimeIsPassedByTheHostTest {

    private static final class ARecordedPause implements PausePort {

        private final List<Long> askedFor = new ArrayList<>();
        private final boolean letsItPass;
        private final int mostPauses;
        private final Duration takenByEach;
        private long clock;

        ARecordedPause(boolean letsItPass) {
            this(letsItPass, Integer.MAX_VALUE);
        }

        ARecordedPause(boolean letsItPass, int mostPauses) {
            this(letsItPass, mostPauses, Duration.ZERO);
        }

        ARecordedPause(boolean letsItPass, int mostPauses, Duration takenByEach) {
            this.letsItPass = letsItPass;
            this.mostPauses = mostPauses;
            this.takenByEach = takenByEach;
        }

        static ARecordedPause taking(Duration takenByEach) {
            return new ARecordedPause(true, 1000, takenByEach);
        }

        @Override
        public boolean pauseFor(long milliseconds) {
            askedFor.add(milliseconds);
            clock += takenByEach.toNanos();
            return letsItPass && askedFor.size() < mostPauses;
        }

        @Override
        public long readNanoseconds() {
            return clock;
        }
    }

    private static Interpreter makeAnInterpreterWithThePause(ARecordedPause pause) {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withPause(pause),
                OutputPort.discard(),
                Bounds.standard());
    }

    @Test
    @DisplayName("a wait asks the host for its whole time, a slice at a time")
    void asksForTheWholeTimeASliceAtATime() {
        ARecordedPause pause = new ARecordedPause(true);
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        String answer = interpreter.display(interpreter.run("wait 0.25"));

        assertThat(pause.askedFor).containsExactly(50L, 50L, 50L, 50L, 50L);
        assertThat(answer).isEqualTo("_");
    }

    @Test
    @DisplayName("a slice is never longer than fifty milliseconds")
    void keepsEverySliceWithinFiftyMilliseconds() {
        ARecordedPause pause = new ARecordedPause(true);
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        interpreter.run("wait 0.07");

        assertThat(pause.askedFor).containsExactly(50L, 20L);
    }

    @Test
    @DisplayName("a wait whose slices take longer than they were asked to ends when its time has gone by")
    void endsByTheClockWhenSlicesTakeLonger() {
        ARecordedPause pause = ARecordedPause.taking(Duration.ofMillis(77));
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        interpreter.run("wait 0.25");

        assertThat(pause.askedFor).containsExactly(50L, 50L, 50L, 19L);
    }

    @ParameterizedTest(name = "slices of {0} ms")
    @CsvSource({"10, 100", "11, 91", "77, 13", "1000, 1"})
    @DisplayName("a second's wait with a window open is a second by the clock, however long a slice takes")
    void endsByTheClockWithAWindowOpen(long taken, int pauses) {
        ARecordedPause pause = ARecordedPause.taking(Duration.ofMillis(taken));
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        interpreter.run("""
                system/view/screen-gob: make gob! []
                append system/view/screen-gob make gob! [size: 10x10]
                wait 1""");

        assertThat(pause.askedFor).hasSize(pauses);
    }

    @Test
    @DisplayName("a slice the clock says was shorter than it was asked to be counts as its whole length")
    void countsAtLeastEachSlice() {
        ARecordedPause pause = ARecordedPause.taking(Duration.ofMillis(30));
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        interpreter.run("wait 0.12");

        assertThat(pause.askedFor).containsExactly(50L, 50L, 20L);
    }

    @Test
    @DisplayName("a host that will not let the time pass ends the wait there")
    void endsTheWaitWhenAPauseDoesNotHappen() {
        ARecordedPause pause = new ARecordedPause(false);
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        String answer = interpreter.display(interpreter.run("wait 1"));

        assertThat(pause.askedFor).containsExactly(50L);
        assertThat(answer).isEqualTo("_");
    }

    @ParameterizedTest
    @ValueSource(strings = {"wait none", "wait [none]", "wait [1 = 2]", "wait [{a}]", "wait [50%]", "wait [[0.001]]"})
    @DisplayName("a wait given neither a length nor a port goes on until it is stopped")
    void goesOnUntilStoppedWithoutLength(String source) {
        ARecordedPause pause = new ARecordedPause(true, 200);
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        interpreter.run(source);

        assertThat(pause.askedFor).hasSize(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"wait 1e15", "wait 9000000000000000000", "wait 290000:00:00"})
    @DisplayName("a wait of more years than anybody has goes on until it is stopped")
    void goesOnUntilStoppedWithAnEndlessLength(String source) {
        ARecordedPause pause = new ARecordedPause(true, 200);
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        interpreter.run(source);

        assertThat(pause.askedFor).hasSize(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"wait []", "wait 0", "wait [{a} 0]", "wait -1"})
    @DisplayName("a wait on an empty block, or for no time, passes none")
    void passesNoTime(String source) {
        ARecordedPause pause = new ARecordedPause(true);
        Interpreter interpreter = makeAnInterpreterWithThePause(pause);

        String answer = interpreter.display(interpreter.run(source));

        assertThat(pause.askedFor).isEmpty();
        assertThat(answer).isEqualTo("_");
    }

    @Test
    @DisplayName("a percent is no length to wait")
    void refusesPercent() {
        Interpreter interpreter = AnInterpreter.create();

        String answer = interpreter.display(interpreter.run("e: try [wait 50%] reduce [e/id e/arg1]"));

        assertThat(answer).isEqualTo("[invalid-arg 50%]");
    }

    @Test
    @Timeout(120)
    @DisplayName("an interpreter given no pause still lets the time pass on its own thread")
    void letsTheTimePassWithTheBuiltInPause() {
        Interpreter interpreter = AnInterpreter.create();

        long started = System.nanoTime();
        interpreter.run("wait 0.2");
        long took = System.nanoTime() - started;

        assertThat(took)
                .as("a wait that did not stop for its time would finish at once")
                .isGreaterThanOrEqualTo(Duration.ofMillis(150).toNanos());
    }
}
