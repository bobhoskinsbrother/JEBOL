package org.jebol.adapter.host;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import javax.swing.JFrame;
import java.awt.Component;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(120)
class PressingInAWindowEndToEndTest {

    private static final String TITLE = "JEBOL pressing in a window";
    private static final Duration PATIENCE = Duration.ofSeconds(15);

    private static final String OPEN_THE_WINDOW = """
            win: view/no-wait/options [words: field 300x24 "hello world"] [title: "%s"]
            seen: copy []
            heard-by-the-gui: :gui-event-port/awake
            gui-event-port/awake: func [event] [
                if find [down up alt-down alt-up aux-down aux-up] event/type [
                    append/only seen reduce [to word! event/type any [event/flags []]]
                ]
                heard-by-the-gui event
            ]
            walk: func [gob name /local found] [
                foreach sub any [gob/pane []] [
                    if all [object? sub/data name = select sub/data 'name] [return sub/data]
                    if found: walk sub name [return found]
                ]
                none
            ]
            words: walk win 'words
            shown: sub-gob? words
            world-at: second map-gob-offset/reverse shown
                1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9
            world-in-window: world-at - win/offset
            selected: does [
                all [words/state/mark-head copy/part words/state/mark-head words/state/mark-tail]
            ]""".formatted(TITLE);

    private Interpreter interpreter;
    private JFrame frame;
    private Component drawable;

    @BeforeEach
    void openTheWindow() {
        interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(DesktopScreen.onThisMachine(new ClasspathFiles())),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(100)));
        run(OPEN_THE_WINDOW);
        frame = findTheFrame();
        drawable = frame.getContentPane();
        takeEventsUntil("the window showing", () -> frame.isShowing());
        run("clear seen");
    }

    @AfterEach
    void closeTheWindow() {
        if (interpreter != null) {
            run("unview win");
        }
    }

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static JFrame findTheFrame() {
        return Arrays.stream(Frame.getFrames())
                .filter(JFrame.class::isInstance)
                .map(JFrame.class::cast)
                .filter(each -> TITLE.equals(each.getTitle()) && each.isDisplayable())
                .findFirst()
                .orElseThrow();
    }

    private void takeEventsUntil(String awaited, BooleanSupplier arrived) {
        long giveUpAt = System.nanoTime() + PATIENCE.toNanos();
        while (!arrived.getAsBoolean()) {
            assertThat(System.nanoTime())
                    .as("still waiting for %s after %s, having heard %s", awaited, PATIENCE, run("seen"))
                    .isLessThan(giveUpAt);
            run("wait [gui-event-port 0:00:00.05]");
        }
    }

    private int countSeen() {
        return Integer.parseInt(run("length? seen"));
    }

    private int[] worldOnScreen() {
        String[] halves = run("world-in-window").split("x");
        return new int[] {(int) Math.round(Double.parseDouble(halves[0])),
                (int) Math.round(Double.parseDouble(halves[1]))};
    }

    private void post(int id, int[] at, int modifiersEx, int clickCount, int button) {
        EventQueue queue = Toolkit.getDefaultToolkit().getSystemEventQueue();
        queue.postEvent(new MouseEvent(drawable, id, System.currentTimeMillis(), modifiersEx,
                at[0], at[1], clickCount, false, button));
    }

    private void click(int[] at, int modifiersEx, int clickCount, int button) {
        post(MouseEvent.MOUSE_PRESSED, at, modifiersEx, clickCount, button);
        post(MouseEvent.MOUSE_RELEASED, at, modifiersEx, clickCount, button);
    }

    @Test
    @DisplayName("a double click on a field's word selects the word, as R3's double click does")
    void aDoubleClickSelectsTheWord() {
        int[] world = worldOnScreen();

        click(world, 0, 1, MouseEvent.BUTTON1);
        click(world, 0, 2, MouseEvent.BUTTON1);

        takeEventsUntil("both clicks", () -> countSeen() >= 4);
        assertThat(run("seen")).isEqualTo("[[down []] [up []] [down [double]] [up []]]");
        assertThat(run("to tag! any [selected {}]")).isEqualTo("<world>");
    }

    @Test
    @DisplayName("a right click reaches the script as alt-down and alt-up, and a middle click as aux-down and aux-up")
    void theRightAndMiddleButtons() {
        int[] world = worldOnScreen();

        click(world, 0, 1, MouseEvent.BUTTON3);
        click(world, 0, 1, MouseEvent.BUTTON2);

        takeEventsUntil("both clicks", () -> countSeen() >= 4);
        assertThat(run("seen")).isEqualTo("[[alt-down []] [alt-up []] [aux-down []] [aux-up []]]");
    }

    @Test
    @DisplayName("a click with control and shift held says both")
    void theKeysHeldAreSaid() {
        click(worldOnScreen(), InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK, 1, MouseEvent.BUTTON1);

        takeEventsUntil("the click", () -> countSeen() >= 2);
        assertThat(run("seen")).isEqualTo("[[down [control shift]] [up [control shift]]]");
    }
}
