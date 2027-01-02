package dev.jebol.adapter.host;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Frame;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.time.Duration;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(120)
class TheKeyboardGoesThroughAFormInAWindowEndToEndTest {

    private static final String TITLE = "JEBOL keys in a window";
    private static final String OPEN_THE_WINDOW = """
            done: copy []
            win: view/no-wait/options [
                one: field do [append done 'one]
                two: field
                notes: area
                go: button "Go" do [append done 'go]
            ] [title: "%s"]
            faces: collect [
                foreach name [one two notes go] [keep reduce [name get-panel-var win name]]
            ]
            with-the-keys: does [
                foreach [name face] faces [
                    if any [
                        same? face guie/focal-face
                        all [select face 'faces  same? first face/faces guie/focal-face]
                    ] [break/return name]
                ]
            ]
            braced: func [text] [rejoin ["{" text "}"]]
            state: does [
                rejoin ["[" with-the-keys " " braced get-face faces/one " " braced get-face faces/two " " mold done "]"]
            ]
            heard: 0
            heard-by-the-gui: :gui-event-port/awake
            gui-event-port/awake: func [event] [
                if find [key control] event/type [heard: heard + 1]
                heard-by-the-gui event
            ]
            focus faces/one""".formatted(TITLE);

    private Interpreter interpreter;
    private JFrame frame;

    @BeforeEach
    void openTheWindow() {
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(DesktopScreen.onThisMachine(new ClasspathFiles())),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(100)));
        run(OPEN_THE_WINDOW);
        frame = Arrays.stream(Frame.getFrames()).filter(JFrame.class::isInstance).map(JFrame.class::cast)
                .filter(each -> TITLE.equals(each.getTitle()) && each.isDisplayable())
                .findFirst().orElseThrow();
        long giveUpAt = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!frame.isShowing()) {
            assertThat(System.nanoTime()).as("the window is not showing").isLessThan(giveUpAt);
            run("wait [gui-event-port 0:00:00.05]");
        }
    }

    @AfterEach
    void closeTheWindow() {
        if (interpreter != null) {
            run("unview win");
        }
    }

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        String answer = interpreter.display(interpreter.run(source));
        assertThat(answer).as(source).doesNotStartWith("** ");
        return answer;
    }

    private void press(int keyCode, char typed, int modifiers) throws Exception {
        run("heard: 0");
        SwingUtilities.invokeAndWait(() -> {
            long when = System.currentTimeMillis();
            frame.dispatchEvent(new KeyEvent(frame, KeyEvent.KEY_PRESSED, when, modifiers, keyCode, typed));
            frame.dispatchEvent(new KeyEvent(frame, KeyEvent.KEY_RELEASED, when, modifiers, keyCode, typed));
        });
        run("loop 20 [if heard > 0 [break] wait [gui-event-port 0:00:00.05]]");
    }

    private void type(char letter) throws Exception {
        press(KeyEvent.getExtendedKeyCodeForChar(letter), letter, 0);
    }

    @Test
    @DisplayName("Tab and Shift+Tab move the keys, and Enter leaves a field and starts a line in an area")
    void goesThroughTheForm() throws Exception {
        type('a');
        press(KeyEvent.VK_TAB, '\t', 0);
        type('b');
        assertThat(run("state")).contains("[two {a} {b} [one]]");

        press(KeyEvent.VK_TAB, '\t', InputEvent.SHIFT_DOWN_MASK);
        assertThat(run("with-the-keys")).isEqualTo("one");

        run("clear done");
        press(KeyEvent.VK_ENTER, '\n', 0);
        assertThat(run("state")).contains("[two {a} {b} [one]]");

        press(KeyEvent.VK_ENTER, '\n', 0);
        assertThat(run("with-the-keys")).isEqualTo("notes");
        type('d');
        press(KeyEvent.VK_ENTER, '\n', 0);
        type('e');
        assertThat(run("equal? get-face faces/notes rejoin [{d} newline {e}]")).isEqualTo("#(true)");

        run("focus faces/go clear done");
        press(KeyEvent.VK_ENTER, '\n', 0);
        assertThat(run("done")).isEqualTo("[go]");
    }
}
