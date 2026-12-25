package org.jebol.dev;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Timeout(value = 40, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class AReloadedAppKeepsItsWindowEndToEndTest {

    private static final String SHOWING_A_WINDOW = """
            Rebol []
            do %part.reb
            view/options make gob! [size: 320x200 color: 10.20.30] compose [title: (window-title)]
            """;

    @TempDir
    Path directory;

    private final BlockingQueue<Titled> shown = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private final AWTEventListener watching = this::hearWindow;
    private Path app;
    private CompletableFuture<Integer> status;

    private record Titled(Frame frame, String title) {
    }

    @BeforeEach
    void start() throws IOException {
        Toolkit.getDefaultToolkit().addAWTEventListener(watching, AWTEvent.WINDOW_EVENT_MASK);
        app = Files.createDirectories(directory.resolve("app"));
        titleWindow("before");
        save("main.reb", SHOWING_A_WINDOW);
        DevCommand command = DevCommand.readFrom(List.of("--screen=window", "-qs", app.toString()));
        status = CompletableFuture.supplyAsync(() -> runApp(command), work -> Thread.ofPlatform().daemon().start(work));
    }

    @AfterEach
    void stop() {
        Toolkit.getDefaultToolkit().removeAWTEventListener(watching);
        SwingUtilities.invokeLater(() -> List.of(Frame.getFrames()).forEach(Frame::dispose));
    }

    private int runApp(DevCommand command) {
        try {
            return DevTools.runApp(command, said::add);
        } catch (IOException failed) {
            throw new IllegalStateException(failed);
        }
    }

    private void hearWindow(AWTEvent event) {
        if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof Frame frame) {
            shown.add(new Titled(frame, frame.getTitle()));
            frame.addPropertyChangeListener("title",
                    changed -> shown.add(new Titled(frame, String.valueOf(changed.getNewValue()))));
        }
    }

    private void save(String name, String contents) throws IOException {
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, app.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void titleWindow(String title) throws IOException {
        save("part.reb", "Rebol []\nwindow-title: {" + title + "}\n");
    }

    private static void pressCloseOn(Frame frame) {
        SwingUtilities.invokeLater(() -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)));
    }

    @Test
    @DisplayName("a changed file shows in the window that is open, and closing it ends the session")
    void showsInTheSameWindow() throws Exception {
        Titled before = shown.take();
        assertThat(before.title()).isEqualTo("before");

        titleWindow("after");

        assertThat(shown.take()).isEqualTo(new Titled(before.frame(), "after"));
        assertThat(status).isNotDone();
        pressCloseOn(before.frame());
        assertThat(status.get()).isZero();
        assertThat(before.frame().isDisplayable()).isFalse();
        assertThat(shown).isEmpty();
    }

    @Test
    @DisplayName("an app that fails leaves its window for the next run, and closing that one ends the session")
    void keepsTheWindowOfARunThatFailed() throws Exception {
        Frame frame = shown.take().frame();

        failOnPurpose();
        assertThat(frame.isShowing()).isTrue();
        titleWindow("mended");
        save("main.reb", SHOWING_A_WINDOW);
        assertThat(shown.take()).isEqualTo(new Titled(frame, "mended"));

        failOnPurpose();
        pressCloseOn(frame);
        assertThat(status.get()).isZero();
    }

    private void failOnPurpose() throws Exception {
        said.clear();
        save("main.reb", "Rebol []\n1 / 0\n");
        while (!said.take().startsWith("The app stopped at an error.")) {
            assertThat(status).isNotDone();
        }
    }
}
