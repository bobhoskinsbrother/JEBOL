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
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnEventWaitsForTheActionThatIsRunningTest {

    private final AtomicInteger timesPainted = new AtomicInteger();

    private final class CountsPaintings implements OneSurfaceScreen.Viewer {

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
            timesPainted.incrementAndGet();
        }
    }

    private final OneSurfaceScreen screen =
            OneSurfaceScreen.showTo(new CountsPaintings(), new WindowHistory(), new ClasspathFiles());
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withScreen(screen), OutputPort.discard(),
            Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(50)));

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private void open(String layout) {
        screen.measure(800, 600);
        answerTo("""
                done: copy []
                middle: func [face /local gob at] [
                    gob: face/gob
                    at: gob/size / 2
                    while [gob/parent <> system/view/screen-gob] [at: at + gob/offset gob: gob/parent]
                    at: at + gob/offset
                    to tag! rejoin [to integer! at/x " " to integer! at/y]
                ]
                w: view/no-wait [""" + layout + """
                ]
                button-number: func [number /local face] [
                    face: w/data/faces/1/faces/:number
                    middle face
                ]
                loop 4 [wait [gui-event-port 0]]""");
    }

    private void click(int buttonNumber) {
        int[] at = Arrays.stream(answerTo("button-number " + buttonNumber).replaceAll("[<>]", "").split(" "))
                .mapToInt(Integer::parseInt).toArray();
        screen.report(ScreenEventType.DOWN, new ScreenEventDetail.At(at[0], at[1]));
        screen.report(ScreenEventType.UP, new ScreenEventDetail.At(at[0], at[1]));
    }

    private void serveWindows() {
        answerTo("loop 6 [wait 0.02]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"wait 0.05", "wait [0.05]", "wait/only 0.05", "wait [other 0.05]", "loop 3 [wait 0]"})
    @DisplayName("a click that comes while an action waits has its action run when that one has ended")
    void runsOneActionAfterTheOther(String waiting) {
        open("""
                button "a" do [append done 'a @waiting append done 'b]""".replace("@waiting", waiting));
        answerTo("other: make port! callback://");

        click(1);
        click(1);
        click(1);
        serveWindows();

        assertThat(answerTo("done")).isEqualTo("[a b a b a b]");
    }

    @Test
    @DisplayName("clicks on several faces keep their order")
    void keepsTheOrder() {
        open("""
                button "a" do [wait 0.05 append done 'a]
                button "b" do [append done 'b]
                button "c" do [append done 'c]""");

        click(1);
        click(3);
        click(2);
        serveWindows();

        assertThat(answerTo("done")).isEqualTo("[a c b]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"gui-event-port", "system/ports/event"})
    @DisplayName("an action that waits for the windows hears them, so one it opens can be answered")
    void hearsTheWindowsItWaitsFor(String port) {
        open("""
                button "a" do [append done 'a wait [@port 0.05] append done 'b]
                button "c" do [append done 'c]""".replace("@port", port));

        click(1);
        click(2);
        serveWindows();

        assertThat(answerTo("done")).isEqualTo("[a c b]");
    }

    @Test
    @DisplayName("an action that waits for nothing, and so for ever, leaves the windows working")
    void hearsTheWindowsInAnEndlessWait() {
        open("""
                button "a" do [append done 'a wait none]
                button "c" do [append done 'c do make error! "out of the endless wait"]""");

        click(1);
        click(2);
        answerTo("try [loop 6 [wait 0.02]]");

        assertThat(answerTo("done")).isEqualTo("[a c]");
    }

    @Test
    @DisplayName("an action that an awaited window runs is not interrupted either")
    void waitsInsideAnAwaitedWindowToo() {
        open("""
                button "a" do [append done 'a wait [gui-event-port 0.3] append done 'b]
                button "c" do [append done 'c wait 0.05 append done 'd]""");

        click(1);
        click(2);
        click(2);
        serveWindows();

        assertThat(answerTo("done")).isEqualTo("[a c d c d b]");
    }

    @Test
    @DisplayName("the window is painted while an action waits, so that it can move something a step at a time")
    void paintsWhileAnActionWaits() {
        open("""
                button "a" do [
                    loop 5 [
                        w/1/offset: w/1/offset + 1x0
                        show w
                        wait 0.03
                    ]
                ]""");
        int before = timesPainted.get();

        click(1);
        serveWindows();

        assertThat(timesPainted.get() - before).isGreaterThanOrEqualTo(5);
    }

    @Test
    @DisplayName("an action that fails leaves the next wait serving the windows as before")
    void servesAgainAfterAFailure() {
        open("""
                button "a" do [append done 'a do make error! "no"]
                button "b" do [append done 'b]""");

        click(1);
        answerTo("try [loop 6 [wait 0.02]]");
        click(2);
        serveWindows();

        assertThat(answerTo("done")).isEqualTo("[a b]");
    }

    @Test
    @DisplayName("thirty clicks on an action that waits do not nest")
    void doesNotNest() {
        open("""
                button "a" do [
                    deep: deep + 1
                    deepest: max deep deepest
                    wait 0.01
                    deep: deep - 1
                    append done 'a
                ]""");
        answerTo("deep: deepest: 0");

        for (int clicked = 0; clicked < 30; clicked++) {
            click(1);
        }
        serveWindows();

        assertThat(answerTo("reduce [deepest length? done]")).isEqualTo("[1 30]");
    }
}
