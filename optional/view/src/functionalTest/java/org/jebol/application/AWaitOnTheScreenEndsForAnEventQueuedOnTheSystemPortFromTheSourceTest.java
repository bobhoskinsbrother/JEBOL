package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.ScreenEventType;
import org.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(20)
class AWaitOnTheScreenEndsForAnEventQueuedOnTheSystemPortFromTheSourceTest {

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withScreen(screen),
            OutputPort.discard(),
            Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(5)));

    private String answer(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("an event a script puts on the system port's queue wakes the screen's own port, and the wait returns that port")
    void untimed() {
        assertThat(answer("""
                window: view/no-wait make gob! [size: 100x100]
                system/ports/event/awake: func [event] [event/type = 'custom]
                append system/ports/system make event! [type: 'time port: system/ports/event]
                append system/ports/system make event! [type: 'custom port: system/ports/event]
                same? system/ports/event wait system/ports/event""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a wait with a time ends before its time in the same way")
    void timed() {
        assertThat(answer("""
                window: view/no-wait make gob! [size: 100x100]
                system/ports/event/awake: func [event] [event/type = 'custom]
                append system/ports/system make event! [type: 'custom port: system/ports/event]
                same? system/ports/event wait [system/ports/event 60]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("an event of the window that wakes the port gives the port too")
    void ofTheWindow() {
        answer("""
                window: view/no-wait make gob! [size: 100x100]
                system/ports/event/awake: func [event] [event/type = 'close]""");
        screen.actAsTheOperator(ScreenEventType.CLOSE, Lists.first(screen.listWhatOpened()));

        assertThat(answer("same? system/ports/event wait system/ports/event")).isEqualTo("#(true)");
    }
}
