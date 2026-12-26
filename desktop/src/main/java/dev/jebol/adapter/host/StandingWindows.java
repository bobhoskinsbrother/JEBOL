package dev.jebol.adapter.host;

import javax.swing.JFrame;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedDeque;

public final class StandingWindows {

    private final ConcurrentLinkedDeque<JFrame> frames;
    private final WindowAdapter closing = new WindowAdapter() {

        @Override
        public void windowClosing(WindowEvent asked) {
            closeAsAsked((JFrame) asked.getWindow());
        }
    };
    private volatile Runnable lastClosed = () -> {
    };

    StandingWindows(Collection<JFrame> frames) {
        this.frames = new ConcurrentLinkedDeque<>(frames);
        frames.forEach(frame -> frame.addWindowListener(closing));
    }

    public static StandingWindows none() {
        return new StandingWindows(List.of());
    }

    public boolean isEmpty() {
        return frames.isEmpty();
    }

    public void whenOperatorClosesLast(Runnable closed) {
        lastClosed = closed;
    }

    public void closeAll() {
        if (!isEmpty()) {
            DesktopScreen.onToolkitThreadAndWaitedFor(() -> {
                for (Optional<JFrame> next = takeOldest(); next.isPresent(); next = takeOldest()) {
                    next.get().dispose();
                }
            });
        }
    }

    Optional<JFrame> takeOldest() {
        Optional<JFrame> oldest = Optional.ofNullable(frames.pollFirst());
        oldest.ifPresent(frame -> frame.removeWindowListener(closing));
        return oldest;
    }

    private void closeAsAsked(JFrame frame) {
        if (frames.remove(frame)) {
            frame.dispose();
            if (isEmpty()) {
                lastClosed.run();
            }
        }
    }
}
