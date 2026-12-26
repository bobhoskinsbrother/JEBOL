package dev.jebol.application;

import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AnInterpreterNeedsAMachineTest {

    @Test
    @DisplayName("ports with no machine are refused with what to start from")
    void refusesPortsWithNoMachine() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Interpreter.createOn(HostPorts.none(), OutputPort.discard(), Bounds.standard()))
                .withMessageContaining("needs a machine")
                .withMessageContaining("new JavaHost().ports()");
    }
}
