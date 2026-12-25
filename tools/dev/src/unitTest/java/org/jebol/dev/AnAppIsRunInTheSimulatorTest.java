package org.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(30)
class AnAppIsRunInTheSimulatorTest {

    private static final OpenSimulator SIMULATOR = new OpenSimulator("65959C81", "iPhone 17 Pro");
    private static final String NOTES = "org.jebol.example.notes";
    private static final String OPEN = "launch --console --terminate-running-process 65959C81 " + NOTES;
    private static final String TO_THE_FRONT = "launch 65959C81 " + NOTES;
    private static final String ITS_PROCESS = NOTES + ": 7212";
    private static final String ANOTHER_PROCESS = NOTES + ": 7344";
    private static final String END = "(the app ends)";
    private static final String HAS_QUIT = "The app has quit. It is opened again when a file is saved.";

    private final StandInSimulator simctl = new StandInSimulator();
    private final OpenPages pages = new OpenPages();
    private final String firstStart = pages.currentStart();
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private final AtomicInteger quits = new AtomicInteger();
    private final AppInSimulator app =
            new AppInSimulator(simctl, SIMULATOR, NOTES, pages::startAgain, quits::incrementAndGet);

    private static final class StandInSimulator implements DeviceTool {

        private final List<String> asked = new CopyOnWriteArrayList<>();
        private final BlockingQueue<String> printed = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> opened = new LinkedBlockingQueue<>();
        private volatile String refused = "nothing";
        private volatile Supplier<String> answer = () -> ITS_PROCESS;

        @Override
        public String run(List<String> arguments) {
            String written = String.join(" ", arguments);
            asked.add(written);
            if (written.contains(refused)) {
                throw new ToolRefused("simctl: refused " + refused);
            }
            return answer.get() + "\n";
        }

        @Override
        public void follow(List<String> arguments, Consumer<String> line) {
            opened.add(String.join(" ", arguments));
            try {
                for (String next = printed.take(); !next.equals(END); next = printed.take()) {
                    line.accept(next);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void close() {
            printed.add(END);
        }
    }

    private Thread run() {
        return Thread.ofVirtual().start(() -> app.runUntilClosed(said::add));
    }

    @Test
    @DisplayName("the app is installed over the one there, and one the simulator refuses is said with its reason")
    void installsTheApp() {
        app.install(Path.of("notes-debug.app"));
        assertThat(simctl.asked).containsExactly("install 65959C81 notes-debug.app");

        simctl.refused = "install";
        assertThatThrownBy(() -> app.install(Path.of("notes-debug.app"))).isInstanceOf(ToolRefused.class)
                .hasMessageContaining("notes-debug.app was not installed in iPhone 17 Pro")
                .hasMessageContaining("simctl: refused install");
    }

    @Test
    @DisplayName("the app is opened afresh, and what it prints is said as it is, without the line simctl adds when it ends")
    void saysWhatItPrints() throws InterruptedException {
        Thread running = run();
        assertThat(simctl.opened.take()).isEqualTo(OPEN);
        simctl.printed.addAll(List.of("one note", "", "  indented: 7212", ITS_PROCESS, END));

        assertThat(said.take()).isEqualTo("one note");
        assertThat(said.take()).isEmpty();
        assertThat(said.take()).isEqualTo("  indented: 7212");
        assertThat(said.take()).isEqualTo(HAS_QUIT);

        app.close();
        running.join();
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a changed file tells the app that is open to start again, and brings it to the front")
    void startsItAgain() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();

        app.startAgain();

        assertThat(pages.currentStart()).isNotEqualTo(firstStart);
        assertThat(simctl.asked).containsExactly(TO_THE_FRONT);
        assertThat(simctl.opened).isEmpty();
        app.close();
        running.join();
    }

    @Test
    @DisplayName("a changed file opens an app that has quit, once")
    void opensOneThatHasQuit() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();
        assertThat(quits).hasValue(0);
        simctl.printed.add(END);
        assertThat(said.take()).isEqualTo(HAS_QUIT);
        assertThat(quits).hasValue(1);

        app.startAgain();

        assertThat(simctl.opened.take()).isEqualTo(OPEN);
        assertThat(simctl.asked).isEmpty();
        app.close();
        running.join();
        assertThat(simctl.opened).isEmpty();
    }

    @Test
    @DisplayName("an app that was brought to the front and then quits is waited for as any other")
    void waitsForOneThatWasBroughtToTheFront() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();
        simctl.answer = () -> "a warning of simctl's own\n" + ITS_PROCESS;
        app.startAgain();
        simctl.printed.addAll(List.of(ITS_PROCESS, END));

        assertThat(said.take()).isEqualTo(HAS_QUIT);
        app.close();
        running.join();
        assertThat(simctl.opened).isEmpty();
    }

    @Test
    @DisplayName("an app that bringing it to the front opened anew, as it was quitting, is opened again to be listened to")
    void opensOneThatQuitAsTheFileChanged() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();
        simctl.answer = () -> ANOTHER_PROCESS;

        app.startAgain();
        simctl.printed.addAll(List.of(ITS_PROCESS, END));

        assertThat(simctl.opened.take()).isEqualTo(OPEN);
        assertThat(said).isEmpty();
        app.close();
        running.join();
    }

    @Test
    @DisplayName("and so is one whose end is heard before it was opened anew")
    void opensOneWhoseEndIsHeardFirst() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();
        simctl.answer = () -> {
            simctl.printed.addAll(List.of(ITS_PROCESS, END));
            assertThat(takeSaid()).isEqualTo(HAS_QUIT);
            return ANOTHER_PROCESS;
        };

        app.startAgain();

        assertThat(simctl.opened.take()).isEqualTo(OPEN);
        app.close();
        running.join();
    }

    private String takeSaid() {
        try {
            return said.take();
        } catch (InterruptedException interrupted) {
            throw new AssertionError(interrupted);
        }
    }

    @Test
    @DisplayName("a simulator that has been shut down is said when a file changes, and the command carries on")
    void saysTheSimulatorIsGone() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();
        simctl.refused = "launch";

        assertThatThrownBy(app::startAgain).isInstanceOf(ToolRefused.class)
                .hasMessageContaining("simctl: refused launch");

        assertThat(running.isAlive()).isTrue();
        app.close();
        running.join();
    }

    @Test
    @DisplayName("it ends when it is told to while it waits for a change to open the app again")
    void endsWhileItWaits() throws InterruptedException {
        Thread running = run();
        simctl.opened.take();
        simctl.printed.add(END);
        assertThat(said.take()).isEqualTo(HAS_QUIT);

        app.close();

        running.join();
        assertThat(simctl.opened).isEmpty();
    }
}
