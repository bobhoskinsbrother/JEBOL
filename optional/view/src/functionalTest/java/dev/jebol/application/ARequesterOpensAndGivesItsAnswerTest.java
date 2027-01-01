package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class ARequesterOpensAndGivesItsAnswerTest {

    private static final String ANSWERING = """
            load-gui
            seen: none
            chosen: none
            answering: open [scheme: 'event]
            answering/awake: func [event /local window panel] [
                window: last system/view/screen-gob/pane
                panel: first window/data/faces
                seen: length? system/view/screen-gob
                close-win-face/result panel chosen
                append system/ports/system/data gui-event-port
                false
            ]
            answer-with: func [value] [
                chosen: value
                append system/ports/system make event! [type: 'custom port: answering]
            ]
            """;

    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withScreen(RecordingScreen.measure(1024, 768)),
            OutputPort.discard(),
            Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));

    private String answer(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("REQUEST opens over the app's window, waits, and gives true for Yes and false for No")
    void request() {
        answer(ANSWERING);

        assertThat(answer("""
                view/no-wait [title "Notes"]
                answer-with true
                yes-chosen: request/ask "Sure?" "Delete <b>every</b> note?"
                answer-with false
                reduce [yes-chosen request/ask "Sure?" "Delete it?" seen length? system/view/screen-gob]"""))
                .isEqualTo("[#(true) #(false) 2 1]");
    }

    @Test
    @DisplayName("ALERT opens over the app's window, and the script goes on when it is closed")
    void alert() {
        answer(ANSWERING);

        assertThat(answer("""
                view/no-wait [title "Notes"]
                answer-with true
                alert ["Saved" 3 "notes"]
                reduce [seen length? system/view/screen-gob]""")).isEqualTo("[2 1]");
    }
}
