package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.ScreenEventDetail;
import dev.jebol.domain.host.ScreenEventType;
import dev.jebol.domain.host.WindowHistory;
import dev.jebol.domain.render.DrawingCommand;
import dev.jebol.domain.render.TextMeasurement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EveryWaitServesTheWindowsFromTheSourceTest {

    private static final String OPENING = """
            seen: copy []
            handle-events [
                name: 'watcher
                priority: 90
                handler: func [event] [append seen event/type  event]
            ]
            view/no-wait make gob! [size: 100x100 color: 1.1.1]
            """;

    private static final class ClicksOnceItIsPainted implements OneSurfaceScreen.Viewer {

        private OneSurfaceScreen screen;
        private int timesPainted;
        private ScreenEventDetail clicksAt = new ScreenEventDetail.At(5, 5);

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public TextMeasurement textMeasurement(DefaultFont carried) {
            return carried.measurement();
        }

        @Override
        public void paint(List<DrawingCommand> painting) {
            timesPainted++;
            if (timesPainted == 1) {
                screen.report(ScreenEventType.DOWN, clicksAt);
                screen.report(ScreenEventType.UP, clicksAt);
            }
        }
    }

    private final ClicksOnceItIsPainted viewer = new ClicksOnceItIsPainted();

    @ParameterizedTest
    @ValueSource(strings = {"loop 4 [wait 0.1]", "wait 0.3", "wait 0:00:00.3", "loop 20 [wait 0]", "wait [0.3]"})
    @DisplayName("a script that opens a window and then waits for time has it painted, and hears a click on it")
    @Timeout(20)
    void paintsAndHearsAClickInATimedWait(String waiting) {
        assertThat(answerTo(OPENING + waiting + " true? find seen 'down")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a button of the GUI is pressed in a script that opens its window and loops on WAIT")
    @Timeout(20)
    void pressesAButtonInATimedWait() {
        viewer.clicksAt = new ScreenEventDetail.At(400, 300);

        assertThat(answerTo("""
                pressed: 0
                view/no-wait [button "Go" do [pressed: pressed + 1]]
                loop 8 [wait 0.1]
                pressed""")).isEqualTo("1");
    }

    @Test
    @DisplayName("with the GUI loaded, a window that is not the GUI's is still heard by Rebol's own handlers")
    @Timeout(20)
    void hearsAWindowThatIsNotTheGuis() {
        assertThat(answerTo("""
                heard: copy []
                append system/ports/event/extra/handlers make object! [
                    name: 'own  priority: 90  handler: func [event] [append heard event/type  event]
                ]
                load-gui
                view/no-wait [button "Go"]
                bare: make gob! [size: 100x100 color: 1.1.1]
                system/ports/event/awake make event! compose [type: 'down window: (bare) offset: 5x5]
                heard = [down]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("with the GUI loaded, an event of no window reaches the GUI's handlers and Rebol's own")
    @Timeout(20)
    void hearsAnEventOfNoWindow() {
        assertThat(answerTo("""
                heard: copy []
                append system/ports/event/extra/handlers make object! [
                    name: 'own  priority: 90  handler: func [event] [append heard 'own  event]
                ]
                view/no-wait [button "Go"]
                handle-events [
                    name: 'guis  priority: 90  do-event: func [event] [append heard 'guis  event]
                ]
                woken: system/ports/event/awake make event! [type: 'time port: none]
                reduce [heard woken]""")).isEqualTo("[[guis own] #(false)]");
    }

    @Test
    @DisplayName("a wait with /only a port of its own leaves the windows' events for the next wait")
    @Timeout(20)
    void leavesTheWindowsAloneWithOnly() {
        assertThat(answerTo(OPENING + """
                other: make port! callback://
                wait/only [other 0.2]
                during: true? find seen 'down
                loop 4 [wait 0.1]
                reduce [during  true? find seen 'down]""")).isEqualTo("[#(false) #(true)]");
    }

    @Test
    @DisplayName("a timed wait takes its time though events arrive in it")
    @Timeout(20)
    void takesItsTimeThoughEventsArrive() {
        long started = System.nanoTime();

        answerTo(OPENING + "wait 0.5");

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(Duration.ofMillis(500));
    }

    private String answerTo(String script) {
        OneSurfaceScreen screen = OneSurfaceScreen.showTo(viewer, new WindowHistory(), new ClasspathFiles());
        viewer.screen = screen;
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.WINDOWS)
                        .withTimeLimit(Duration.ofSeconds(10)));
        screen.measure(800, 600);
        interpreter.defineNewWordsIn(script);
        return interpreter.display(interpreter.run(script));
    }
}
