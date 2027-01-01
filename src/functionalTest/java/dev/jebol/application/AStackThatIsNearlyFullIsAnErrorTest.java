package dev.jebol.application;

import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.value.Value;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AStackThatIsNearlyFullIsAnErrorTest {

    private static final class SmallMachine implements MachinePort {

        private final MachinePort machine = AnInterpreter.standardPorts().machine();
        private boolean isFull;
        private int timesAsked;

        @Override
        public boolean isStackNearlyFull() {
            timesAsked++;
            return isFull;
        }

        @Override
        public String operatingSystem() {
            return machine.operatingSystem();
        }

        @Override
        public char fileSeparator() {
            return machine.fileSeparator();
        }

        @Override
        public String homeDirectory() {
            return machine.homeDirectory();
        }

        @Override
        public String currentDirectory() {
            return machine.currentDirectory();
        }

        @Override
        public long processNumber() {
            return machine.processNumber();
        }

        @Override
        public Value launcherFor(String root, String dataDirectory) {
            return machine.launcherFor(root, dataDirectory);
        }
    }

    private final SmallMachine machine = new SmallMachine();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withMachine(machine), OutputPort.discard(), Bounds.standard());

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "either true [down n + 1] []",
            "foreach x [1] [down n + 1]",
            "do [down n + 1]",
            "do/next [down n + 1] 'rest",
            "apply :down reduce [n + 1]",
            "parse [1] [integer! (down n + 1)]",
            "sort/compare [1 2] func [a b] [down n + 1 true]"})
    @DisplayName("nesting on a stack that is nearly full is an error the script can catch, and it goes on")
    void raisesAnError(String body) {
        answerTo("deepest: 0 down: func [n] [deepest: max deepest n if n < 200 [" + body + "]]");
        machine.isFull = true;

        assertThat(answerTo("failure: try [down 1] reduce [failure/type failure/id deepest < 40 1 + 1]"))
                .isEqualTo("[Internal stack-overflow #(true) 2]");

        machine.isFull = false;
        assertThat(answerTo("down 1 deepest")).isEqualTo("200");
    }

    @Test
    @DisplayName("what does not nest works on a full one")
    void leavesShallowWorkAlone() {
        machine.isFull = true;

        assertThat(answerTo("loop 3 [foreach x [1 2] [if x = 2 [x + 1]]]")).isEqualTo("3");
    }

    @Test
    @DisplayName("a loop inside a deep call does not ask the machine each time round")
    void asksSeldom() {
        answerTo("""
                down: func [n] [
                    either n > 0 [down n - 1] [loop 10000 [if true [if true [if true [1]]]]]
                ]""");
        machine.timesAsked = 0;

        for (int depth = 1; depth <= 40; depth++) {
            answerTo("down " + depth);
        }

        assertThat(machine.timesAsked).isBetween(40, 1000);
    }
}
