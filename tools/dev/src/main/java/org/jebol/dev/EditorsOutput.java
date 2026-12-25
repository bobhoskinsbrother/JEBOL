package org.jebol.dev;

import org.jebol.debug.dap.PrintedText;
import org.jebol.debug.dap.RunFollower;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class EditorsOutput {

    private final PrintStream stream = PrintedText.showTo(this::show);
    private final List<RunFollower> readers = new CopyOnWriteArrayList<>();

    PrintStream stream() {
        return stream;
    }

    PrintStream besides(PrintStream terminal) {
        PrintStream read = PrintedText.showTo(this::show, terminal.charset());
        return new PrintStream(new OutputStream() {
            @Override
            public void write(int octet) {
                terminal.write(octet);
                read.write(octet);
            }

            @Override
            public void write(byte[] octets, int from, int length) {
                terminal.write(octets, from, length);
                read.write(octets, from, length);
            }

            @Override
            public void flush() {
                terminal.flush();
                read.flush();
            }
        }, true, terminal.charset());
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
