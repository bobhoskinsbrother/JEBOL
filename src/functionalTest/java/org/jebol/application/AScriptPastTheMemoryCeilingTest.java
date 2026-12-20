package org.jebol.application;

import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.SeriesMemory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
class AScriptPastTheMemoryCeilingTest {

    private static final long ROOM_ABOVE_WHAT_IS_HELD = 48L * 1024 * 1024;
    private static final int GARBAGE_PIECE = 64 * 1024;
    private static final int CHECK_WITHIN_EACH_ARRAY = 32;
    private static final int SMALLEST_BYTES_AN_ARRAY_TAKES = 131072 * 4;
    private static final int MOST_ARRAYS_THE_ROOM_HOLDS =
            (int) (ROOM_ABOVE_WHAT_IS_HELD / SMALLEST_BYTES_AN_ARRAY_TAKES);

    private static String run(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static Interpreter withCeiling(long ceiling) {
        return Interpreter.createOn(PlatformUnderTest.current().ports(), OutputPort.discard(),
                AnInterpreter.stretchForThePlatform(Bounds.standard()
                        .withTimeLimit(Duration.ofSeconds(60))
                        .withCheckEvery(CHECK_WITHIN_EACH_ARRAY)
                        .withMemoryCeiling(ceiling)));
    }

    private static long heldAfterCollecting() {
        Runtime runtime = Runtime.getRuntime();
        SeriesMemory.collectNow();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static void leaveGarbageOfTwiceTheRoom() {
        List<byte[]> dropped = new ArrayList<>();
        for (long left = 2 * ROOM_ABOVE_WHAT_IS_HELD; left > 0; left -= GARBAGE_PIECE) {
            dropped.add(new byte[GARBAGE_PIECE]);
        }
        dropped.clear();
    }

    @Test
    @DisplayName("a script that grows past the ceiling gets REBOL's own no-memory error, and the interpreter goes on")
    void growingPastTheCeilingIsNoMemory() {
        leaveGarbageOfTwiceTheRoom();
        Interpreter interpreter = withCeiling(heldAfterCollecting() + ROOM_ABOVE_WHAT_IS_HELD);

        assertThat(run(interpreter, """
                held: copy []
                e: try [forever [append/only held array/initial 131072 0]]
                all [error? e e/type = 'internal e/id = 'no-memory]
                """)).isEqualTo("#(true)");
        int retained = Integer.parseInt(run(interpreter, """
                length? held
                """));
        assertThat(retained).isGreaterThan(8).isLessThan(MOST_ARRAYS_THE_ROOM_HOLDS);
        assertThat(run(interpreter, """
                held: none
                length? copy [recovered]
                """)).isEqualTo("1");
    }

    @Test
    @DisplayName("a script that makes garbage well past the ceiling, holding little, is never stopped")
    void garbageIsNotHeld() {
        Interpreter interpreter = withCeiling(heldAfterCollecting() + ROOM_ABOVE_WHAT_IS_HELD);

        assertThat(run(interpreter, """
                loop 200 [array/initial 131072 0]
                true
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("without a ceiling, the bounds hold none")
    void standardBoundsHoldNone() {
        assertThat(Bounds.standard().hasMemoryCeiling()).isFalse();
        assertThat(Bounds.standard().withMemoryCeiling(1024).hasMemoryCeiling()).isTrue();
    }
}
