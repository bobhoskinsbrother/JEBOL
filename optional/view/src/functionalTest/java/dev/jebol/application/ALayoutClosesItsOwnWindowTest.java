package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class ALayoutClosesItsOwnWindowTest {

    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withScreen(RecordingScreen.measure(1024, 768)),
            OutputPort.discard(),
            Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));

    private String answer(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("MAP-GOB-OFFSET/REVERSE stops at the gob that is a window, as R3's does, and gives the place in it")
    void stopsAtTheWindow() {
        assertThat(answer("""
                inner: make gob! [offset: 3x4 size: 10x10]
                outer: make gob! [offset: 20x30 size: 50x50]
                append outer inner
                window: make gob! [offset: 100x100 size: 200x200]
                append window outer
                before: map-gob-offset/reverse inner 1x1
                view/no-wait/as-is window
                during: map-gob-offset/reverse inner 1x1
                unview window
                after: map-gob-offset/reverse inner 1x1
                reduce [
                    same? before/1 window before/2
                    same? during/1 window during/2
                    same? after/1 window after/2
                ]""")).isEqualTo("[#(true) 24x35 #(true) 24x35 #(true) 24x35]");
    }

    @Test
    @DisplayName("a button whose action is CLOSE closes the window it is in, and leaves the others")
    void closes() {
        assertThat(answer("""
                first-window: view/no-wait [title "One" done: button "Done" close]
                second-window: view/no-wait [title "Two" done: button "Done" close]
                do-face get-panel-var first-window 'done
                left: copy system/view/screen-gob/pane
                do-face get-panel-var second-window 'done
                reduce [length? left same? first left second-window length? system/view/screen-gob]"""))
                .isEqualTo("[1 #(true) 0]");
    }
}
