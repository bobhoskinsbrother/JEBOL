package org.jebol.dev;

import org.jebol.debug.dap.PrintedText;
import org.jebol.debug.dap.RunFollower;

import java.io.PrintStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class EditorsOutput {

    private final PrintStream stream = PrintedText.showTo(this::show);
    private final List<RunFollower> readers = new CopyOnWriteArrayList<>();

    PrintStream stream() {
        return stream;
    }

    void showTo(RunFollower follower) {
        if (!readers.contains(follower)) {
            readers.add(follower);
        }
    }

    void stopShowingTo(RunFollower follower) {
        readers.remove(follower);
    }

    private void show(String text) {
        readers.forEach(told -> told.appPrinted(text));
    }
}
