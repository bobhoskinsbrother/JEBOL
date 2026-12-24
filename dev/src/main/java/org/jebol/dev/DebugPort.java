package org.jebol.dev;

import org.jebol.debug.Debugger;
import org.jebol.debug.SourceFiles;
import org.jebol.debug.dap.DapSession;
import org.jebol.debug.dap.DebuggedApp;
import org.jebol.debug.dap.Launch;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Optional;
import java.util.function.Consumer;

final class DebugPort implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int WAITING_TO_CONNECT = 5;

    private final ServerSocket listening;
    private final Debugger debugger;
    private final SourceFiles files;
    private final DevSession app;
    private final Consumer<String> say;
    private Optional<Connection> current = Optional.empty();
    private boolean isClosed;

    private DebugPort(ServerSocket listening, Debugger debugger, SourceFiles files, DevSession app,
                      Consumer<String> say) {
        this.listening = listening;
        this.debugger = debugger;
        this.files = files;
        this.app = app;
        this.say = say;
    }

    static DebugPort open(int port, Debugger debugger, SourceFiles files, DevSession app, Consumer<String> say)
            throws IOException {
        DebugPort opened = new DebugPort(
                new ServerSocket(port, WAITING_TO_CONNECT, InetAddress.getByAddress(LOOPBACK)),
                debugger, files, app, say);
        Thread.ofPlatform().daemon().name("jebol-debug-port").start(opened::acceptEditors);
        return opened;
    }

    String address() {
        return listening.getInetAddress().getHostAddress() + ":" + listening.getLocalPort();
    }

    private void acceptEditors() {
        try {
            while (true) {
                accept(listening.accept());
            }
        } catch (IOException closed) {
            if (!listening.isClosed()) {
                say.accept("No editor can connect any more: " + closed.getMessage());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private void accept(Socket socket) throws IOException, InterruptedException {
        Optional<Connection> before = current();
        if (before.isPresent() && !before.get().hasLeft()) {
            socket.close();
            return;
        }
        if (before.isPresent()) {
            before.get().awaitEnd();
        }
        begin(new Connection(socket));
    }

    private synchronized Optional<Connection> current() {
        return current;
    }

    private synchronized void begin(Connection connection) throws IOException {
        if (isClosed) {
            connection.socket.close();
            return;
        }
        current = Optional.of(connection);
        connection.serving.start();
    }

    private synchronized void forget(Connection connection) {
        if (current.equals(Optional.of(connection))) {
            current = Optional.empty();
        }
    }

    @Override
    public synchronized void close() throws IOException {
        isClosed = true;
        listening.close();
        current.ifPresent(connection -> connection.session.tellOver());
    }

    private final class Connection implements DebuggedApp {

        private final Socket socket;
        private final DapSession session;
        private final Thread serving = Thread.ofPlatform().daemon().name("jebol-debugged-by-editor")
                .unstarted(this::serve);

        private Connection(Socket socket) throws IOException {
            this.socket = socket;
            socket.setTcpNoDelay(true);
            session = new DapSession(socket.getInputStream(), socket.getOutputStream(), debugger, files, this);
        }

        private void serve() {
            try (socket) {
                session.serve();
            } catch (IOException lost) {
                say.accept("The debugger's connection was closed: " + lost.getMessage());
            } finally {
                forget(this);
            }
        }

        private boolean hasLeft() {
            return session.hasLeft();
        }

        private void awaitEnd() throws InterruptedException {
            serving.join();
        }

        @Override
        public void launch(Launch asked) {
            throw new IllegalArgumentException("the app is running already: use attach");
        }

        @Override
        public void attach() {
        }

        @Override
        public void begin() {
        }

        @Override
        public void startAgain() {
            app.startAgain();
        }

        @Override
        public void end() {
            app.stop();
        }

        @Override
        public boolean endsWithItsEditor() {
            return false;
        }
    }
}
