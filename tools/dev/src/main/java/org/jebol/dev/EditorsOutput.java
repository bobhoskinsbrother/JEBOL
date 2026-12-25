package org.jebol.dev;

import org.jebol.debug.dap.PrintedText;
import org.jebol.debug.dap.RunFollower;

import java.io.PrintStream;
import java.util.Optional;

final class EditorsOutput {

    private final PrintStream stream = PrintedText.showTo(this::show);
    private volatile Optional<RunFollower> reader = Optional.empty();

    PrintStream stream() {
        return stream;
    }

    void showTo(RunFollower follower) {
        reader = Optional.of(follower);
    }

    private void show(String text) {
        reader.ifPresent(told -> told.appPrinted(text));
    }
}
