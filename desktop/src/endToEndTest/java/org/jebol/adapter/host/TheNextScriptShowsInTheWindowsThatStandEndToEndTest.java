package org.jebol.adapter.host;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Point;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@ExtendWith(ThreadsShownOnTimeout.class)
class TheNextScriptShowsInTheWindowsThatStandEndToEndTest {

    private static final Duration PATIENCE = Duration.ofSeconds(15);

    private static final String HEAR_EVERYTHING = """
            seen: copy []
            handle-events [
                name: 'watcher
                priority: 90
                handler: func [event] [append seen event/type if event/type = 'key [append seen event/key] event]
            ]
            """;

    private final List<Script> scripts = new ArrayList<>();
    private StandingWindows left = StandingWindows.none();

    private static final class Script {

        private final DesktopScreen screen;
        private final Interpreter interpreter;

        private Script(StandingWindows standing) {
            screen = DesktopScreen.onThisMachine(new ClasspathFiles()).showingIn(standing);
            interpreter = Interpreter.createOn(
                    AnInterpreter.standardPorts().withScreen(screen), OutputPort.discard(),
                    Bounds.standard().grant(HostService.WINDOWS).withTimeLimit(Duration.ofSeconds(100)));
            run(HEAR_EVERYTHING);
        }

        private String run(String source) {
            interpreter.defineNewWordsIn(source);
            return interpreter.display(interpreter.run(source));
        }

        private void open(String word, String title, String size) {
            run(word + ": view/no-wait/options make gob! [size: " + size + " color: 10.20.30] [title: {" + title + "}]");
        }

        private void takeEventsUntil(BooleanSupplier arrived) {
            long giveUpAt = System.nanoTime() + PATIENCE.toNanos();
            while (!arrived.getAsBoolean()) {
                assertThat(System.nanoTime()).as("still waiting, having heard %s", run("seen")).isLessThan(giveUpAt);
                run("wait [system/ports/event 0.05]");
            }
        }

        private void takeEventsUntilHeard(String type) {
            takeEventsUntil(() -> run("not none? find seen '" + type).equals("#(true)"));
        }

        private StandingWindows end() {
            interpreter.close();
            return screen.leaveWindows();
        }
    }

    private Script start() {
        Script next = new Script(left);
        scripts.add(next);
        return next;
    }

    @AfterEach
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void closeEveryWindow() {
        scripts.forEach(each -> each.end().closeAll());
        left.closeAll();
    }

    private static List<JFrame> framesTitled(String title) {
        return Arrays.stream(Frame.getFrames())
                .filter(JFrame.class::isInstance)
                .map(JFrame.class::cast)
                .filter(each -> title.equals(each.getTitle()) && each.isDisplayable())
                .toList();
    }

    private static JFrame onlyFrameTitled(String title) {
        List<JFrame> found = framesTitled(title);
        assertThat(found).as("the windows titled %s", title).hasSize(1);
        return found.getFirst();
    }

    private static <T> T onTheToolkit(Supplier<T> asked) {
        AtomicReference<T> answer = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> answer.set(asked.get()));
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(stopped);
        } catch (InvocationTargetException failed) {
            throw new IllegalStateException(failed.getCause());
        }
        return answer.get();
    }

    private static Dimension drawableSize(JFrame frame) {
        return onTheToolkit(() -> frame.getContentPane().getSize());
    }

    private static void typeInto(JFrame frame, char key) {
        onTheToolkit(() -> {
            frame.dispatchEvent(new KeyEvent(frame, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0,
                    KeyEvent.getExtendedKeyCodeForChar(key), key));
            return key;
        });
    }

    private static void pressCloseOn(JFrame frame) {
        onTheToolkit(() -> {
            frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
            return frame;
        });
    }

    @Test
    @DisplayName("the next script's window is the one that stands, where it was, with its own title, size and picture")
    void showsInTheStandingWindow() {
        Script first = start();
        first.open("win", "the first script", "320x200");
        JFrame frame = onlyFrameTitled("the first script");
        first.takeEventsUntilHeard("resize");
        Point opened = onTheToolkit(frame::getLocation);
        onTheToolkit(() -> {
            frame.setLocation(opened.x + 60, opened.y + 40);
            return frame;
        });
        first.takeEventsUntil(() -> !onTheToolkit(frame::getLocation).equals(opened));
        first.takeEventsUntil(() -> first.run("win/size").equals("320x200"));
        Point moved = onTheToolkit(frame::getLocation);
        Component firstPicture = onTheToolkit(frame::getContentPane);

        left = first.end();
        assertThat(frame.isShowing()).as("the window stands between the two scripts").isTrue();
        Script second = start();
        second.open("win", "the second script", "400x240");

        assertThat(onlyFrameTitled("the second script")).isSameAs(frame);
        assertThat(framesTitled("the first script")).isEmpty();
        second.takeEventsUntil(() -> drawableSize(frame).equals(new Dimension(400, 240)));
        Point standsAt = onTheToolkit(frame::getLocation);
        assertThat(standsAt).isEqualTo(moved);
        Component secondPicture = onTheToolkit(frame::getContentPane);
        assertThat(secondPicture).isNotSameAs(firstPicture);
        second.takeEventsUntilHeard("resize");
        assertThat(second.run("win/size")).isEqualTo("400x240");
    }

    @Test
    @DisplayName("what is typed reaches the script that runs now, and nothing typed before reaches it")
    void typingReachesTheScriptThatRuns() {
        Script first = start();
        first.open("win", "typed into", "320x200");
        JFrame frame = onlyFrameTitled("typed into");
        typeInto(frame, 'a');
        left = first.end();
        typeInto(frame, 'b');

        Script second = start();
        second.open("win", "typed into", "320x200");
        typeInto(frame, 'c');

        second.takeEventsUntilHeard("key");
        assertThat(second.run("""
                #"c" = select seen 'key
                """)).isEqualTo("#(true)");
        assertThat(second.run("find next find seen 'key 'key")).isEqualTo("_");
    }

    @Test
    @DisplayName("a window that was maximised stays so, and the next script hears it is and fills it")
    void staysMaximised() {
        Script first = start();
        first.open("win", "maximised", "320x200");
        JFrame frame = onlyFrameTitled("maximised");
        first.takeEventsUntilHeard("resize");
        first.run("gui-metric/set 'maximize win");
        first.takeEventsUntilHeard("maximize");
        first.takeEventsUntil(() -> drawableSize(frame).width > 400);

        left = first.end();
        Script second = start();
        second.open("win", "maximised", "320x200");
        second.takeEventsUntilHeard("maximize");

        int state = onTheToolkit(frame::getExtendedState);
        assertThat(state).isEqualTo(Frame.MAXIMIZED_BOTH);
        Dimension filled = drawableSize(frame);
        assertThat(second.run("win/size")).isEqualTo(filled.width + "x" + filled.height);
    }

    @Test
    @DisplayName("each window opened takes the oldest that stands, and one left over closes when the script waits")
    void closesWhatIsNotTaken() {
        Script first = start();
        first.open("one", "window one", "320x200");
        first.open("two", "window two", "300x180");
        JFrame oldest = onlyFrameTitled("window one");
        JFrame newest = onlyFrameTitled("window two");
        left = first.end();

        Script second = start();
        second.run("wait 0.01");
        assertThat(newest.isDisplayable()).as("a wait before any window closes nothing").isTrue();
        second.open("only", "the only window", "320x200");
        assertThat(onlyFrameTitled("the only window")).isSameAs(oldest);
        second.run("wait [system/ports/event 0.01]");

        assertThat(newest.isDisplayable()).isFalse();
        assertThat(oldest.isShowing()).isTrue();
    }

    @Test
    @DisplayName("windows no script runs in close when the operator closes them, and the last one says so")
    void theOperatorClosesWhatStands() throws Exception {
        Script first = start();
        first.open("one", "standing one", "320x200");
        first.open("two", "standing two", "300x180");
        JFrame one = onlyFrameTitled("standing one");
        JFrame two = onlyFrameTitled("standing two");
        CountDownLatch closed = new CountDownLatch(1);

        left = first.end();
        left.whenOperatorClosesLast(closed::countDown);
        pressCloseOn(one);
        assertThat(one.isDisplayable()).isFalse();
        assertThat(two.isDisplayable()).isTrue();
        assertThat(closed.getCount()).isOne();

        pressCloseOn(two);
        closed.await();
        assertThat(two.isDisplayable()).isFalse();
    }
}
