package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class TheGuiHearsBackAndForwardTest {

    private static final String A_GUI_WINDOW_THAT_WATCHES_ITS_HISTORY = """
            load-gui
            seen: copy []
            handle-events [
                name: 'watcher
                priority: 90
                do-event: func [event] [
                    if find [back forward] event/type [append seen reduce [to word! event/type event/data]]
                    event
                ]
            ]
            go 'a
            go 'b
            w: view/no-wait [text "hello"]
            wait [gui-event-port 0]""";

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);

    private Interpreter showingAGuiWindow() {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).grant(HostService.NAVIGATION)
                        .withTimeLimit(Duration.ofSeconds(50)));
        answerTo(interpreter, A_GUI_WINDOW_THAT_WATCHES_ITS_HISTORY);
        return interpreter;
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("Back and Forward carry no window, and with the GUI loaded they reach its handlers rather than raising an error")
    void backAndForwardReachTheHandlers() {
        Interpreter interpreter = showingAGuiWindow();

        assertThat(answerTo(interpreter, """
                go-back
                loop 3 [wait [gui-event-port 0]]
                go-forward
                loop 3 [wait [gui-event-port 0]]
                seen""")).isEqualTo("[back [a] forward [b]]");
    }

    @Test
    @DisplayName("a face a handler changes on Back is drawn then, as after a window's own event, not left waiting for the next one")
    void whatAHandlerChangesIsShown() {
        Interpreter interpreter = showingAGuiWindow();

        assertThat(answerTo(interpreter, """
                handle-events [
                    name: 'shower
                    priority: 80
                    do-event: func [event] [show-later w  event]
                ]
                go-back
                loop 3 [wait [gui-event-port 0]]
                empty? guie/shows""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("and the window still takes its own events after them")
    void theWindowStillWorksAfterThem() {
        Interpreter interpreter = showingAGuiWindow();

        assertThat(answerTo(interpreter, """
                go-back
                loop 3 [wait [gui-event-port 0]]
                tail? system/view/screen-gob""")).isEqualTo("#(false)");
    }
}
