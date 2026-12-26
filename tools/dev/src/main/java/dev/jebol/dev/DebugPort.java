package dev.jebol.dev;

import dev.jebol.debug.dap.ConnectedEditors;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.function.Consumer;

final class DebugPort implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int WAITING_TO_CONNECT = 5;

    private final ServerSocket listening;
    private final ConnectedEditors editors;
    private final Consumer<String> say;

    private DebugPort(ServerSocket listening, ConnectedEditors editors, Consumer<String> say) {
        this.listening = listening;
        this.editors = editors;
        this.say = say;
    }

    static DebugPort open(int port, ConnectedEditors editors, Consumer<String> say) throws IOException {
        DebugPort opened = new DebugPort(
                new ServerSocket(port, WAITING_TO_CONNECT, InetAddress.getByAddress(LOOPBACK)), editors, say);
        Thread.ofPlatform().daemon().name("jebol-debug-port").start(opened::acceptEditors);
        return opened;
    }

    int number() {
        return listening.getLocalPort();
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
        }
    }

    @Override
    public void close() throws IOException {
        listening.close();
        editors.close();
    }
}
