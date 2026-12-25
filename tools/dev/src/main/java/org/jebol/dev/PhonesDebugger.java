package org.jebol.dev;

import org.jebol.debug.dap.LineToApp;
import org.jebol.debug.dap.RunElsewhere;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

final class PhonesDebugger implements DebuggedOnPhone {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};

    private final RunElsewhere run;
    private final List<String> foldersHere;
    private final Consumer<String> say;
    private Optional<LineToApp> line = Optional.empty();

    PhonesDebugger(RunElsewhere run, List<String> foldersHere, Consumer<String> say) {
        this.run = run;
        this.foldersHere = foldersHere;
        this.say = say;
    }

    @Override
    public List<String> foldersHere() {
        return foldersHere;
    }

    @Override
    public int newestStart() {
        return run.newestStart();
    }

    @Override
    public synchronized void connect(int portHere) {
        close();
        try {
            Socket phone = new Socket(InetAddress.getByAddress(LOOPBACK), portHere);
            line = Optional.of(LineToApp.open(new SocketLine(phone), run));
        } catch (IOException unreachable) {
            say.accept("The app cannot be reached for an editor: " + unreachable.getMessage());
        }
    }

    @Override
    public synchronized void connectAgain(int portHere) {
        if (line.isPresent()) {
            connect(portHere);
        }
    }

    @Override
    public synchronized void close() {
        try {
            if (line.isPresent()) {
                line.get().close();
            }
        } catch (IOException unclosed) {
            say.accept("The debugger's connection was not closed: " + unclosed.getMessage());
        }
        line = Optional.empty();
    }
}
