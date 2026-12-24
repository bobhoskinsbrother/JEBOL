package org.jebol.dev;

import org.jebol.debug.Debugger;
import org.jebol.debug.SourceFiles;
import org.jebol.debug.dap.OneEditorAtATime;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.function.Consumer;

final class DebugPort implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int WAITING_TO_CONNECT = 5;

    private final ServerSocket listening;
    private final OneEditorAtATime editors;
    private final Consumer<String> say;

    private DebugPort(ServerSocket listening, OneEditorAtATime editors, Consumer<String> say) {
        this.listening = listening;
        this.editors = editors;
        this.say = say;
    }

    static DebugPort open(int port, Debugger debugger, SourceFiles files, DevSession app, Consumer<String> say)
            throws IOException {
        DebugPort opened = new DebugPort(
                new ServerSocket(port, WAITING_TO_CONNECT, InetAddress.getByAddress(LOOPBACK)),
                new OneEditorAtATime(debugger, files, new AppRunHere(app), say), say);
        Thread.ofPlatform().daemon().name("jebol-debug-port").start(opened::acceptEditors);
        return opened;
    }

    String address() {
        return listening.getInetAddress().getHostAddress() + ":" + listening.getLocalPort();
    }

    private void acceptEditors() {
        try {
            while (true) {
                editors.accept(new SocketLine(listening.accept()));
            }
        } catch (IOException closed) {
            if (!listening.isClosed()) {
                say.accept("No editor can connect any more: " + closed.getMessage());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() throws IOException {
        listening.close();
        editors.close();
    }

    private record AppRunHere(DevSession session) implements OneEditorAtATime.RunningApp {

        @Override
        public void startAgain() {
            session.startAgain();
        }

        @Override
        public void end() {
            session.stop();
        }
    }

    private record SocketLine(Socket socket) implements OneEditorAtATime.Line {

        @Override
        public InputStream arriving() throws IOException {
            socket.setTcpNoDelay(true);
            return socket.getInputStream();
        }

        @Override
        public OutputStream leaving() throws IOException {
            return socket.getOutputStream();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
