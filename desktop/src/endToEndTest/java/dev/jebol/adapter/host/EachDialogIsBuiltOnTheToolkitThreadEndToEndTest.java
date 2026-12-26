package dev.jebol.adapter.host;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Dialog;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.HierarchyEvent;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("opens-a-real-window")
@Execution(ExecutionMode.SAME_THREAD)
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
@ExtendWith(ThreadsShownOnTimeout.class)
class EachDialogIsBuiltOnTheToolkitThreadEndToEndTest {

    private static final String TOOLKIT_THREAD = "the toolkit's thread";

    private final Queue<String> builders = new ConcurrentLinkedQueue<>();
    private final DesktopWindows windows = DesktopWindows.onThisMachine();
    private final AWTEventListener watcher = this::noteTheBuilderAndCancelTheDialog;

    @BeforeEach
    void watchWhatIsBuilt() {
        Toolkit.getDefaultToolkit().addAWTEventListener(watcher,
                AWTEvent.HIERARCHY_EVENT_MASK | AWTEvent.WINDOW_EVENT_MASK);
    }

    @AfterEach
    void stopWatching() {
        Toolkit.getDefaultToolkit().removeAWTEventListener(watcher);
    }

    private void noteTheBuilderAndCancelTheDialog(AWTEvent event) {
        if (event instanceof HierarchyEvent) {
            builders.add(SwingUtilities.isEventDispatchThread() ? TOOLKIT_THREAD : Thread.currentThread().getName());
        }
        if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof Dialog) {
            DesktopWindows.dismissDialogs();
        }
    }

    @Test
    @DisplayName("the window that asks for a folder is, and cancelling it chooses none, each of the three times it is asked")
    void theFolderWindow() {
        for (int asked = 1; asked <= 3; asked++) {
            assertThat(windows.chooseDirectory(Optional.empty(), Optional.of("Which folder?"))).isEmpty();
        }

        assertThat(builders).containsOnly(TOOLKIT_THREAD);
    }

    @Test
    @DisplayName("the window that asks for a file is, to open one and to save one, and cancelling it chooses none")
    void theFileWindow() {
        assertThat(windows.chooseFiles(false, true, Optional.empty(), Optional.empty(), List.of("Text", "*.txt")))
                .isEmpty();
        assertThat(windows.chooseFiles(true, false, Optional.of("notes.txt"), Optional.empty(), List.of())).isEmpty();

        assertThat(builders).containsOnly(TOOLKIT_THREAD);
    }

    @Test
    @DisplayName("the window that asks for a colour is, and cancelling it chooses none")
    void theColourWindow() {
        assertThat(windows.chooseColour(Optional.of(new int[] {10, 20, 30}))).isEmpty();

        assertThat(builders).containsOnly(TOOLKIT_THREAD);
    }

    @Test
    @DisplayName("the window that asks for a password is, and cancelling it gives none")
    void thePasswordWindow() {
        assertThat(windows.askForPassword()).isEmpty();

        assertThat(builders).containsOnly(TOOLKIT_THREAD);
    }
}
